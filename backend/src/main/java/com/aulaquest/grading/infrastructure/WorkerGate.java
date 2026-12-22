package com.aulaquest.grading.infrastructure;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.grading.application.WorkerCredential;
import com.aulaquest.grading.application.WorkerService;
import com.aulaquest.grading.domain.rules.Lease;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * La puerta del API del worker: todo pedido bajo {@value #PREFIX} pasa por acá antes de su endpoint, exista o no
 * (los endpoints son {@code @PublicEndpoint} porque no hay sesión de persona). Primero la credencial: si no es la
 * configurada, 401. Después, si la ruta es de un trabajo ({@code {jobId}} en la ruta), el lease de
 * {@value #LEASE_HEADER}: si no tiene la forma de un lease o no es el de ese trabajo, 404, igual que un trabajo que no
 * existe. Una ruta nueva bajo el prefijo no puede saltearse esto: lo registra {@link GradingWebConfig} para el prefijo
 * entero.
 */
public class WorkerGate implements HandlerInterceptor {

	public static final String PREFIX = "/api/v1/grading/worker";
	public static final String LEASE_HEADER = "X-Grading-Lease";
	static final String JOB_ID = "jobId";

	private final WorkerCredential credential;
	private final WorkerService worker;

	WorkerGate(WorkerCredential credential, WorkerService worker) {
		this.credential = credential;
		this.worker = worker;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!credential.accepts(request.getHeader(HttpHeaders.AUTHORIZATION))) {
			throw new ProblemException(ProblemType.UNAUTHENTICATED, "Falta la credencial del worker o no es válida.");
		}
		Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
		if (variables instanceof Map<?, ?> map && map.containsKey(JOB_ID)) {
			Optional<UUID> jobId = parse(String.valueOf(map.get(JOB_ID)));
			Optional<String> leaseHash = Lease.hashOfPresented(request.getHeader(LEASE_HEADER));
			if (jobId.isEmpty() || leaseHash.isEmpty() || !worker.recognizes(jobId.get(), leaseHash.get())) {
				throw new ProblemException(ProblemType.NOT_FOUND, "No hay un trabajo con ese lease.");
			}
		}
		return true;
	}

	private static Optional<UUID> parse(String value) {
		try {
			return Optional.of(UUID.fromString(value));
		} catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}
}
