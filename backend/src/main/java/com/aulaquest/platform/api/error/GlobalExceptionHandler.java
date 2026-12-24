package com.aulaquest.platform.api.error;

import java.util.LinkedHashMap;
import java.util.Map;

import com.aulaquest.platform.spi.error.DatabaseOutage;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemKind;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.json.BrokenTextMessage;
import com.aulaquest.platform.spi.json.LoneSurrogate;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.hibernate.JDBCException;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * El único manejador de errores del backend. Ningún módulo declara el suyo: lanza
 * {@link ProblemException} con un tipo del catálogo (lo verifica ArchUnit).
 *
 * <p>La respuesta nunca lleva mensajes de excepciones ajenas, SQL, nombres de clase ni nada de lo que
 * llegó en el pedido: el detalle real va al log.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
	private static final String RETRY_AFTER_SECONDS = "retryAfterSeconds";

	@ExceptionHandler(ProblemException.class)
	public ResponseEntity<ProblemDetail> handleProblem(ProblemException exception) {
		ProblemDetail problem = problem(exception.type(), exception.getMessage());
		exception.properties().forEach(problem::setProperty);
		ResponseEntity.BodyBuilder response = ResponseEntity.status(exception.type().status());
		// Cuánto esperar va también como encabezado: es lo que entienden los clientes HTTP genéricos.
		if (exception.properties().get(RETRY_AFTER_SECONDS) instanceof Number seconds) {
			response.header(HttpHeaders.RETRY_AFTER, String.valueOf(seconds.longValue()));
		}
		return response.body(problem);
	}

	/** Devuelve los campos rechazados: es lo que el cliente necesita para corregir. */
	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ProblemDetail handleValidation(MethodArgumentNotValidException exception) {
		Map<String, String> errors = new LinkedHashMap<>();
		exception.getBindingResult().getFieldErrors().forEach(error ->
				errors.putIfAbsent(error.getField(), error.getDefaultMessage()));

		ProblemDetail problem = problem(ProblemType.VALIDATION_ERROR, "La solicitud contiene campos inválidos.");
		problem.setProperty("errors", errors);
		return problem;
	}

	/** Al log van solo las clases: el mensaje de Jackson copia trozos del cuerpo, que puede traer una clave o un token. */
	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ProblemDetail handleUnreadableBody(HttpMessageNotReadableException exception, HandlerMethod handler) {
		log.info("Cuerpo ilegible: {}", exception.getMostSpecificCause().getClass().getName());
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof LoneSurrogate broken) {
				return loneSurrogate(broken.field(), handler.getMethodAnnotation(BrokenTextMessage.class));
			}
		}
		return problem(ProblemType.VALIDATION_ERROR, "El cuerpo de la solicitud no se puede interpretar.");
	}

	/** Dice el campo como lo dicen los errores de validación, o lo que pidió el endpoint, y nunca el texto. */
	private static ProblemDetail loneSurrogate(String field, BrokenTextMessage own) {
		if (own != null) {
			return problem(ProblemType.VALIDATION_ERROR, own.value());
		}
		String message = "Tiene medio carácter (un surrogate suelto), que no se puede guardar.";
		ProblemDetail problem = problem(ProblemType.VALIDATION_ERROR,
				"Un texto de la solicitud tiene medio carácter (un surrogate suelto).");
		if (!field.isEmpty()) {
			problem.setProperty("errors", Map.of(field, message));
		}
		return problem;
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
		return problem(ProblemType.VALIDATION_ERROR,
				"El parámetro '" + exception.getName() + "' no tiene el formato esperado.");
	}

	/** También recibe lo que la cadena de seguridad rechaza antes del controller. */
	@ExceptionHandler(AuthenticationException.class)
	public ProblemDetail handleUnauthenticated(AuthenticationException exception) {
		return problem(ProblemType.UNAUTHENTICATED, "Hace falta iniciar sesión para esta operación.");
	}

	@ExceptionHandler(AccessDeniedException.class)
	public ProblemDetail handleAccessDenied(AccessDeniedException exception) {
		log.info("Acceso denegado: {}", exception.getMessage());
		return problem(ProblemType.FORBIDDEN, "No tiene permiso para realizar esta operación.");
	}

	@ExceptionHandler({OptimisticLockingFailureException.class, PessimisticLockingFailureException.class})
	public ProblemDetail handleConcurrentModification(RuntimeException exception) {
		log.info("Modificación concurrente: {}", exception.getMessage());
		return problem(ProblemType.CONCURRENT_MODIFICATION,
				"Otra operación modificó este registro. Vuelva a cargarlo e intente de nuevo.");
	}

	/**
	 * Choque con lo que ya hay (409), salvo que la base diga que el dato en sí no sirve (SQLSTATE 22: texto que no
	 * puede guardar, fecha o número fuera de rango): eso es 400. Lo segundo no debería llegar acá, se rechaza antes;
	 * es la red para lo que se escape.
	 */
	@ExceptionHandler(DataIntegrityViolationException.class)
	public ProblemDetail handleDataIntegrity(DataIntegrityViolationException exception) {
		if (isInvalidData(exception)) {
			log.warn("La base rechazó un dato de la solicitud: {}", describe(exception));
			return problem(ProblemType.VALIDATION_ERROR, "Un dato de la solicitud no se puede guardar.");
		}
		log.warn("Violación de integridad al persistir: {}", describe(exception));
		return problem(ProblemType.CONFLICT, "La operación choca con un dato ya existente.");
	}

	/** Un parámetro que Tomcat no puede leer: es culpa del pedido, y su mensaje copia el nombre y el valor. */
	@ExceptionHandler(InvalidParameterException.class)
	public ResponseEntity<ProblemDetail> handleUnreadableParameter(InvalidParameterException exception) {
		log.info("Parámetro ilegible: {}", exception.getClass().getName());
		ProblemType type = typeForStatus(exception.getErrorCode());
		return ResponseEntity.status(type.status())
				.body(problem(type, "La solicitud no se puede procesar tal como fue enviada."));
	}

	@ExceptionHandler({CannotCreateTransactionException.class, DataAccessResourceFailureException.class})
	public ProblemDetail handleUnavailable(Exception exception) {
		log.error("La base no respondió", exception);
		return problem(ProblemType.SERVICE_UNAVAILABLE,
				"El servicio no pudo atender el pedido. Intente de nuevo en unos segundos.");
	}

	/**
	 * Todo lo demás. Lo que Spring MVC ya clasificó (ruta inexistente, método no permitido, parámetro
	 * ausente) trae su status; cualquier otra cosa es un bug y se loguea completa.
	 */
	@ExceptionHandler(Exception.class)
	public ResponseEntity<ProblemDetail> handleOther(Exception exception) {
		// Una conexión cortada a mitad de una consulta llega como JpaSystemException o parecidas.
		if (DatabaseOutage.causedBy(exception)) {
			return ResponseEntity.status(ProblemType.SERVICE_UNAVAILABLE.status()).body(handleUnavailable(exception));
		}
		if (exception instanceof ErrorResponse response) {
			ProblemType type = typeForStatus(response.getStatusCode().value());
			return ResponseEntity.status(type.status())
					.headers(response.getHeaders())
					.body(problem(type, "La solicitud no se puede procesar tal como fue enviada."));
		}
		log.error("Excepción no controlada", exception);
		return ResponseEntity.status(ProblemType.INTERNAL_ERROR.status())
				.body(problem(ProblemType.INTERNAL_ERROR, "Ocurrió un error inesperado."));
	}

	private static boolean isInvalidData(Throwable exception) {
		String state = sqlState(exception);
		return state != null && state.startsWith("22");
	}

	private static String sqlState(Throwable exception) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof JDBCException database) {
				return database.getSQLState();
			}
		}
		return null;
	}

	/** Solo nombres y códigos: el mensaje y la traza de estas excepciones pueden copiar los valores de la fila. */
	private static String describe(Throwable exception) {
		String constraint = null;
		for (Throwable cause = exception; cause != null && constraint == null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException violation) {
				constraint = violation.getConstraintName();
			}
		}
		return "restriccion=" + constraint + " sqlstate=" + sqlState(exception) + " causa="
				+ NestedExceptionUtils.getMostSpecificCause(exception).getClass().getName();
	}

	private static ProblemType typeForStatus(int status) {
		return switch (status) {
			case 404 -> ProblemType.NOT_FOUND;
			case 405 -> ProblemType.METHOD_NOT_ALLOWED;
			case 406 -> ProblemType.NOT_ACCEPTABLE;
			case 415 -> ProblemType.UNSUPPORTED_MEDIA_TYPE;
			case 503 -> ProblemType.SERVICE_UNAVAILABLE;
			default -> status < 500 ? ProblemType.VALIDATION_ERROR : ProblemType.INTERNAL_ERROR;
		};
	}

	private static ProblemDetail problem(ProblemKind type, String detail) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(type.status()), detail);
		problem.setType(type.uri());
		problem.setTitle(type.title());
		return problem;
	}
}
