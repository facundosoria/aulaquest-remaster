package com.aulaquest.platform.spi.error;

/**
 * Los {@code type} de error transversales de la API (Problem Details, RFC 9457) y los de los módulos que
 * ya estaban cuando se agregó {@link ProblemKind}.
 *
 * <p>El {@code type} es lo único de un error pensado para que lo lea el front, así que es contrato:
 * nunca se le cambia el significado a uno publicado. Cada tipo tiene un solo status. Un tipo nuevo de un
 * módulo no va acá: va en un enum de su {@code spi} que implementa {@link ProblemKind}.
 */
public enum ProblemType implements ProblemKind {

	// --- Transversales ---
	VALIDATION_ERROR("validation-error", 400, "Solicitud inválida"),
	UNAUTHENTICATED("unauthenticated", 401, "Sin sesión válida"),
	FORBIDDEN("forbidden", 403, "Acceso denegado"),
	/** La cuenta entró con una clave inicial: hasta cambiarla no puede usar casi nada. */
	PASSWORD_CHANGE_REQUIRED("password-change-required", 403, "Hay que cambiar la contraseña"),
	/** También lo que es de otra organización: para quien no tiene acceso, el recurso no existe. */
	NOT_FOUND("not-found", 404, "Recurso no encontrado"),
	METHOD_NOT_ALLOWED("method-not-allowed", 405, "Método no permitido"),
	NOT_ACCEPTABLE("not-acceptable", 406, "Formato no disponible"),
	/** Conflicto de negocio: recargar no lo resuelve. */
	CONFLICT("conflict", 409, "Conflicto"),
	/** Otra operación llegó primero: recargar y reintentar lo resuelve. */
	CONCURRENT_MODIFICATION("concurrent-modification", 409, "Modificación concurrente"),
	/** El cuerpo del pedido pasa del tope de tamaño de la instalación o de su ruta. Nada cambió. */
	PAYLOAD_TOO_LARGE("payload-too-large", 413, "Cuerpo demasiado grande"),
	UNSUPPORTED_MEDIA_TYPE("unsupported-media-type", 415, "Tipo de contenido no soportado"),
	/** Se pasó un límite de intentos. Lleva {@code retryAfterSeconds} y el encabezado {@code Retry-After}. */
	TOO_MANY_ATTEMPTS("too-many-attempts", 429, "Demasiados intentos"),
	/** Nunca lleva detalle interno. */
	INTERNAL_ERROR("internal-error", 500, "Error interno"),
	SERVICE_UNAVAILABLE("service-unavailable", 503, "Servicio no disponible"),

	// --- identity ---
	/** El mismo para un email que no existe y para una clave equivocada. */
	INVALID_CREDENTIALS("invalid-credentials", 401, "Credenciales inválidas"),
	/** La sesión venció, se cerró, o se usó dos veces un token de renovación. Hay que volver a entrar. */
	SESSION_CLOSED("session-closed", 401, "Sesión cerrada"),
	ACCOUNT_SUSPENDED("account-suspended", 403, "Cuenta suspendida"),
	ACCOUNT_PENDING_ACTIVATION("account-pending-activation", 403, "Cuenta sin activar"),
	/** El mismo para un código equivocado, vencido o ya usado, y para un desafío que no existe. */
	INVALID_CODE("invalid-code", 400, "Código inválido"),
	/** El mismo para un enlace usado, vencido, anulado por otro más nuevo o inventado. */
	INVALID_LINK("invalid-link", 400, "Enlace inválido"),

	/** Se aceptó, o se mandó, una versión de los términos que no es la vigente. Lleva {@code currentVersion} si hay. */
	TERMS_OUTDATED("terms-outdated", 409, "Los términos cambiaron"),

	/** Venció el plazo para aceptar los términos: hay que aceptarlos antes de seguir. */
	TERMS_NOT_ACCEPTED("terms-not-accepted", 403, "Falta aceptar los términos"),

	// --- courses ---
	/**
	 * Inscribirse a una cohorte que no lo permite. Lleva {@code reason}: {@code NOT_ACTIVE} (borrador o
	 * archivada), {@code CLOSED} (fuera del período) o {@code FULL} (sin lugar).
	 */
	COHORT_NOT_OPEN("cohort-not-open", 409, "La cohorte no acepta inscripciones"),
	/** Archivar con algo pendiente. Lleva {@code reason} y, si se puede contar, {@code count}. */
	COHORT_ARCHIVE_BLOCKED("cohort-archive-blocked", 409, "La cohorte no se puede archivar"),
	/** Nombre de materia, nombre corto o nombre de cohorte que ya usa otra. Lleva {@code field}. */
	NAME_TAKEN("name-taken", 409, "Nombre en uso"),

	// --- economy ---
	/** Un cobro o una anulación dejaría el saldo negativo. Nada cambió. */
	INSUFFICIENT_FUNDS("insufficient-funds", 409, "Saldo insuficiente"),
	/** Un crédito dejaría el saldo por encima de 9.999.999.999,99. Nada cambió. */
	BALANCE_LIMIT("balance-limit", 409, "Saldo máximo alcanzado"),
	/** Un movimiento sobre una cuenta cerrada (alumno retirado o cohorte archivada). */
	ACCOUNT_CLOSED("account-closed", 409, "Cuenta cerrada"),
	/** Vidas compradas que pasan el máximo de la organización. Nada cambió. */
	LIFE_CAP_REACHED("life-cap-reached", 409, "Máximo de vidas alcanzado"),
	/** Reservar una vida para un intento sin vidas disponibles. */
	NO_LIVES_LEFT("no-lives-left", 409, "Sin vidas disponibles"),

	// --- challenges ---
	/** Abrir un intento en un desafío que no está publicado, ya venció o es de una cohorte que no está activa. */
	CHALLENGE_NOT_OPEN("challenge-not-open", 409, "El desafío no admite intentos"),
	/** Publicar un desafío sin contenido listo. Lleva {@code reason}: el motivo corto que da el contenido. */
	CONTENT_NOT_READY("content-not-ready", 409, "El contenido del desafío no está listo"),
	/** Guardar una respuesta en un intento cerrado o con la hora ya pasada. Nada cambió. */
	ATTEMPT_CLOSED("attempt-closed", 409, "El intento está cerrado"),
	/**
	 * Abrir un intento que una condición de apertura ({@code challenges.spi.AttemptOpeningCondition}) niega. Lleva
	 * {@code reason}: el motivo corto que da la condición. Nada cambió.
	 */
	CHALLENGE_LOCKED("challenge-locked", 409, "El desafío todavía no se puede intentar"),

	// --- market ---
	/**
	 * Comprar una oferta que no se puede comprar. Lleva {@code reason}: {@code COHORT_NOT_ACTIVE},
	 * {@code INACTIVE}, {@code EXPIRED} o {@code SOLD_OUT}. Nada cambió.
	 */
	OFFER_UNAVAILABLE("offer-unavailable", 409, "La oferta no se puede comprar"),

	// --- chat ---
	/** Escribir donde solo se lee. Lleva {@code reason}: {@code COHORT_ARCHIVED}, {@code NO_SHARED_ACTIVE_COHORT} o {@code BLOCKED}. */
	CHAT_READ_ONLY("chat-read-only", 409, "La sala es de solo lectura"),
	/** Más de 10 mensajes en 5 segundos. Lleva {@code retryAfterSeconds} y el encabezado {@code Retry-After}. */
	CHAT_RATE_LIMITED("chat-rate-limited", 429, "Demasiados mensajes"),

	// --- community ---
	/** Cualquier escritura con la cohorte archivada: la comunidad queda de solo lectura. */
	COMMUNITY_READ_ONLY("community-read-only", 409, "La comunidad es de solo lectura"),
	/**
	 * Responder una publicación cerrada o bloqueada, o comentar o votar una bloqueada. Lleva {@code status}:
	 * {@code CLOSED} o {@code LOCKED}. Nada cambió.
	 */
	POST_NOT_OPEN("post-not-open", 409, "La publicación no admite esto"),
	/** El foro 51 de una cohorte o el comentario 101 de una publicación o respuesta. Lleva {@code limit}. */
	COMMUNITY_LIMIT("community-limit", 409, "Se llegó al tope"),

	// --- roadmap ---
	/**
	 * Guardar una regla, mover un nodo o cambiar una sección cierra un ciclo de requisitos. Lleva {@code cycle}: los
	 * pasos del ciclo. Nada cambió.
	 */
	RULE_CYCLE("rule-cycle", 409, "La regla cierra un ciclo"),
	/** Borrar un nodo o una sección (o pasar a recuperación un nodo) que nombra una regla. Lleva {@code referencedBy}. */
	REFERENCED_BY_RULE("referenced-by-rule", 409, "Lo nombra una regla"),
	/** Borrar una sección que tiene nodos. Nada cambió. */
	SECTION_NOT_EMPTY("section-not-empty", 409, "La sección tiene nodos"),
	/** Agregar al camino un desafío que ya está en otro nodo. Lleva {@code nodeId}. Nada cambió. */
	CHALLENGE_ALREADY_IN_ROADMAP("challenge-already-in-roadmap", 409, "El desafío ya está en el camino"),
	/** Acreditar XP con una referencia ya usada con otra XP, otro alumno u otra cohorte. Nada cambió. */
	XP_CREDIT_MISMATCH("xp-credit-mismatch", 409, "La referencia ya se usó con otros datos"),
	/** Acreditar XP a un alumno que no cursa la cohorte. Nada cambió. */
	STUDENT_NOT_ENROLLED("student-not-enrolled", 409, "El alumno no cursa la cohorte"),
	// --- grading ---
	/** La misma clave de pedido de corrección con otros datos. Nada cambió. */
	GRADING_REQUEST_MISMATCH("grading-request-mismatch", 409, "La clave del pedido ya se usó con otros datos"),
	/** El alumno ya tiene 3 trabajos sin terminar. Lleva {@code retryAfterSeconds}. */
	GRADING_BUSY("grading-busy", 429, "Demasiadas correcciones en curso"),
	/** Hay 100 trabajos esperando en la cola de la instalación. Lleva {@code retryAfterSeconds}. */
	GRADING_QUEUE_FULL("grading-queue-full", 429, "La cola de corrección está llena"),
	/** Un resultado para un trabajo que ya terminó con otro resultado (por ejemplo, {@code SOURCE_TOO_LARGE}). */
	GRADING_JOB_CLOSED("grading-job-closed", 409, "El trabajo ya terminó"),
	/** El cuerpo del resultado del worker pasa de 1 MiB. */
	GRADING_RESULT_TOO_LARGE("grading-result-too-large", 413, "Resultado demasiado grande"),
	/** Quien encoló no pudo dar el código o las pruebas del trabajo. El trabajo sigue: el worker puede reintentar. */
	GRADING_SOURCE_UNAVAILABLE("grading-source-unavailable", 502, "Archivos del trabajo no disponibles");

	private final String code;
	private final int status;
	private final String title;

	ProblemType(String code, int status, String title) {
		this.code = code;
		this.status = status;
		this.title = title;
	}

	@Override
	public String code() {
		return code;
	}

	@Override
	public int status() {
		return status;
	}

	@Override
	public String title() {
		return title;
	}
}
