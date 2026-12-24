package com.aulaquest.grading.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * La credencial con la que el worker llama al monolito ({@code grading/plan.md}, "Enfoque"). Sin valor (la variable
 * {@code AULAQUEST_GRADING_WORKER_TOKEN} sin definir) el API del worker responde 401 a todo. Con valor tiene que ser
 * de 32 a 512 caracteres de los que admite un token {@code Bearer} ({@code [A-Za-z0-9-._~+/]}, con {@code =} al
 * final): si no, la aplicación no arranca.
 *
 * @param workerToken       la credencial compartida con el worker; nunca se escribe en un log
 * @param minWorkerContract la versión del contrato que tiene que declarar un worker para recibir trabajo
 *                          ({@code grading-confianza/plan.md}, "Worker y monolito"). Sin configurar, 1: entra cualquiera.
 *                          Va de 1 a {@value #CONTRACT}; otro valor frenaría a todos, así que la aplicación no arranca
 */
@ConfigurationProperties("aulaquest.grading")
public record WorkerSettings(String workerToken, Integer minWorkerContract) {

	/** La versión del contrato del worker que habla este monolito: con 2, el resultado suma la imagen y los motivos. */
	public static final int CONTRACT = 2;
	public static final int MIN_TOKEN = 32;
	public static final int MAX_TOKEN = 512;

	@ConstructorBinding
	public WorkerSettings {
		if (minWorkerContract == null) {
			minWorkerContract = 1;
		}
		if (minWorkerContract < 1 || minWorkerContract > CONTRACT) {
			throw new IllegalArgumentException("aulaquest.grading.min-worker-contract va de 1 a " + CONTRACT + ".");
		}
		if (workerToken != null && workerToken.isEmpty()) {
			workerToken = null;
		}
		if (workerToken != null && !isValid(workerToken)) {
			throw new IllegalArgumentException("aulaquest.grading.worker-token tiene que tener de " + MIN_TOKEN + " a "
					+ MAX_TOKEN + " caracteres de un token Bearer (letras, dígitos, -._~+/ y = al final).");
		}
	}

	public WorkerSettings(String workerToken) {
		this(workerToken, null);
	}

	@Override
	public String toString() {
		return "WorkerSettings[workerToken=" + (workerToken == null ? "sin configurar" : "configurada") + "]";
	}

	private static boolean isValid(String token) {
		if (token.length() < MIN_TOKEN || token.length() > MAX_TOKEN) {
			return false;
		}
		int end = token.length();
		while (end > 0 && token.charAt(end - 1) == '=') {
			end--;
		}
		if (end == 0) {
			return false;
		}
		for (int i = 0; i < end; i++) {
			char c = token.charAt(i);
			boolean letterOrDigit = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
			if (!letterOrDigit && "-._~+/".indexOf(c) < 0) {
				return false;
			}
		}
		return true;
	}
}
