package com.aulaquest.grading.api;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.grading.application.WorkerService;
import com.aulaquest.grading.application.WorkerSettings;
import com.aulaquest.grading.application.WorkerService.Claim;
import com.aulaquest.grading.application.WorkerService.FileKind;
import com.aulaquest.grading.application.WorkerService.ResultInput;
import com.aulaquest.grading.application.WorkerService.ResultReceipt;
import com.aulaquest.grading.domain.rules.BoundedCopy;
import com.aulaquest.grading.domain.rules.Lease;
import com.aulaquest.grading.domain.rules.ResultLimits;
import com.aulaquest.grading.domain.rules.ResultLimits.SuiteInput;
import com.aulaquest.grading.domain.rules.WorkerContract;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.json.NulText;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonRawValue;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

/**
 * El API del worker ({@code grading/plan.md}, "API del worker"). Todo lo que cuelga de este prefijo pasa antes por
 * {@code WorkerGate}: la credencial y, en las rutas de un trabajo, el lease. Son {@link PublicEndpoint} porque quien
 * llama no es una persona con sesión.
 */
@RestController
@RequestMapping(WorkerController.PREFIX)
class WorkerController {

	static final String PREFIX = "/api/v1/grading/worker";
	static final String LEASE_HEADER = "X-Grading-Lease";
	static final String TAR = "application/x-tar";

	private final WorkerService worker;
	private final ObjectReader results;

	WorkerController(WorkerService worker, JsonMapper json) {
		this.worker = worker;
		// El mapper de la aplicación (enteros y enums estrictos) y además: ni campos desconocidos, ni claves
		// repetidas, ni nada después del objeto.
		this.results = json.readerFor(ResultBody.class)
				.with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
						DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
				.with(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
				// La salida de un programa puede traer U+0000: se le saca al guardarla (ResultLimits).
				.withAttribute(NulText.ALLOWED, true);
	}

	/** {@code contract} es optativo: un worker que no lo manda es de la versión 1. */
	record ClaimRequest(String workerId, List<String> profiles, Integer contract) {
	}

	record Limits(double cpus, int pids, int timeoutSeconds, int memoryMb) {
	}

	/**
	 * Sin alumno, organización ni quién encoló. El plan de corrida va tal como se encoló: un objeto JSON.
	 * {@code contract} es la versión que habla el monolito, y solo va si el worker declaró 2 o más: a uno que no la
	 * declara le llega la respuesta de siempre, sin el campo.
	 */
	record ClaimResponse(UUID jobId, String lease, Instant leaseExpiresAt, String profile, Limits limits,
			@JsonRawValue String runPlan, @JsonInclude(JsonInclude.Include.NON_NULL) Integer contract) {

		static ClaimResponse of(Claim claim, Integer declared) {
			return new ClaimResponse(claim.jobId(), claim.lease(), claim.leaseExpiresAt(), claim.profile().key(),
					new Limits(claim.profile().cpus(), claim.profile().pids(), claim.timeoutSeconds(), claim.memoryMb()),
					claim.runPlan(),
					WorkerContract.answer(declared, WorkerSettings.CONTRACT));
		}
	}

	record SuiteBody(String suiteId, BigDecimal earned, BigDecimal max, Integer passedTests, Integer totalTests,
			String reason) {
	}

	record ResultBody(String outcome, String reason, List<SuiteBody> suites, String stdout, String stderr,
			Long durationMs, String image) {
	}

	record ResultResponse(UUID jobId, boolean repeated) {
	}

	@PostMapping(path = "/claims", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PublicEndpoint
	ResponseEntity<ClaimResponse> claim(@RequestBody ClaimRequest request) {
		return worker.claim(request.workerId(), request.profiles(), request.contract())
				.map(claim -> ResponseEntity.ok(ClaimResponse.of(claim, request.contract())))
				.orElseGet(() -> ResponseEntity.noContent().build());
	}

	@GetMapping("/jobs/{jobId}/source")
	@PublicEndpoint
	void source(@PathVariable UUID jobId, @RequestHeader(LEASE_HEADER) String lease, HttpServletResponse response)
			throws IOException {
		download(jobId, lease, FileKind.SOURCE, response);
	}

	@GetMapping("/jobs/{jobId}/tests")
	@PublicEndpoint
	void tests(@PathVariable UUID jobId, @RequestHeader(LEASE_HEADER) String lease, HttpServletResponse response)
			throws IOException {
		download(jobId, lease, FileKind.TESTS, response);
	}

	/**
	 * El cuerpo se lee acá, acotado: un byte más que el tope y se corta con 413, sin leer el resto ni parsear nada.
	 */
	@PostMapping(path = "/jobs/{jobId}/result", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PublicEndpoint
	ResultResponse result(@PathVariable UUID jobId, @RequestHeader(LEASE_HEADER) String lease,
			HttpServletRequest request) throws IOException {
		String leaseHash = leaseHash(lease);
		if (request.getContentLengthLong() > ResultLimits.MAX_BODY_BYTES) {
			throw tooLarge();
		}
		byte[] body = request.getInputStream().readNBytes(ResultLimits.MAX_BODY_BYTES + 1);
		if (body.length > ResultLimits.MAX_BODY_BYTES) {
			throw tooLarge();
		}
		ResultBody parsed;
		try {
			parsed = results.readValue(body);
		} catch (JacksonException e) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El resultado no es un JSON válido.");
		}
		if (parsed == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta el resultado.");
		}
		List<SuiteInput> suites = parsed.suites() == null ? null : parsed.suites().stream()
				.map(suite -> suite == null ? null
						: new SuiteInput(suite.suiteId(), suite.earned(), suite.max(), suite.passedTests(),
								suite.totalTests(), suite.reason()))
				.toList();
		ResultReceipt receipt = worker.submitResult(jobId, leaseHash, new ResultInput(parsed.outcome(),
				parsed.reason(), suites, parsed.stdout(), parsed.stderr(), parsed.durationMs(), parsed.image()));
		return new ResultResponse(receipt.jobId(), receipt.repeated());
	}

	/**
	 * Copia en flujo y sin transacción, contando bytes. Si el archivo pasa el tope, el trabajo queda rechazado y el
	 * pedido se corta: la excepción sale con la respuesta ya empezada como {@code application/x-tar}, el manejador de
	 * errores no puede escribir un problema en ese tipo y la excepción llega al contenedor, que cierra la conexión sin
	 * terminar el cuerpo. El worker ve una respuesta incompleta, nunca más de 10 MiB ni un 200 completo. No hay una API
	 * del Servlet para cortar a propósito; que siga cortando lo vigila
	 * {@code WorkerApiIT.un_codigo_de_10_mib_y_un_byte_corta_el_pedido_y_rechaza_el_trabajo}.
	 */
	private void download(UUID jobId, String lease, FileKind kind, HttpServletResponse response) throws IOException {
		String leaseHash = leaseHash(lease);
		try (InputStream in = worker.open(jobId, leaseHash, kind)) {
			response.setContentType(TAR);
			response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
			BoundedCopy.Result copied = BoundedCopy.copy(in, response.getOutputStream(), BoundedCopy.MAX_SOURCE_BYTES);
			if (copied.exceeded()) {
				worker.rejectTooLarge(jobId, leaseHash);
				throw new IOException("El archivo del trabajo " + jobId + " pasa de " + BoundedCopy.MAX_SOURCE_BYTES
						+ " bytes: se corta.");
			}
		}
	}

	private static String leaseHash(String lease) {
		return Lease.hashOfPresented(lease)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No hay un trabajo con ese lease."));
	}

	private static ProblemException tooLarge() {
		return new ProblemException(ProblemType.GRADING_RESULT_TOO_LARGE,
				"El resultado pasa de " + ResultLimits.MAX_BODY_BYTES + " bytes.");
	}
}
