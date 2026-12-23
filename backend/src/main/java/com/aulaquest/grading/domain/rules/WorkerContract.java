package com.aulaquest.grading.domain.rules;

/** Qué se le contesta a un worker sobre la versión del contrato ({@code grading-confianza/plan.md}, "Worker y monolito"). */
public final class WorkerContract {

	/**
	 * La versión desde la que un worker sabe de la imagen y los motivos, y espera que se le diga la del monolito. Queda
	 * en 2 aunque el monolito pase a hablar una mayor: si no, un worker de la 2 dejaría de mandar la imagen.
	 */
	private static final int ANSWERED_SINCE = 2;

	private WorkerContract() {
	}

	/**
	 * @param declared la versión que declaró el worker, o {@code null} si no la dijo
	 * @param spoken   la que habla el monolito
	 * @return {@code spoken} si el worker declaró 2 o más; si no, {@code null}: el campo no va
	 */
	public static Integer answer(Integer declared, int spoken) {
		return declared != null && declared >= ANSWERED_SINCE ? spoken : null;
	}
}
