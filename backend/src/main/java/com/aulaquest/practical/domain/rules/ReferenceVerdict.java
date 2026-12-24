package com.aulaquest.practical.domain.rules;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.grading.spi.SuiteResult;

/**
 * Cuándo aprueba la prueba de la solución ({@code grading-confianza/spec.md}, "La solución y su prueba"): una corrida
 * aprueba si terminó y en todas las suites del plan hubo al menos una prueba y aprobaron todas. Para publicar son dos
 * corridas con las mismas cantidades; un control, una, y si no aprueba, otra que es la que vale.
 */
public final class ReferenceVerdict {

	/** Motivo de una corrida que terminó con alguna suite sin aprobar entera; cuál y por qué está en sus suites. */
	public static final String NOT_ALL_PASSED = "NOT_ALL_PASSED";
	public static final String UNSTABLE_TEST_COUNT = "UNSTABLE_TEST_COUNT";
	public static final String IMAGE_CHANGED = "IMAGE_CHANGED";

	private ReferenceVerdict() {
	}

	/** Cómo salió una corrida de la solución. */
	public sealed interface Round {

		record Approved(String image, Map<String, Integer> counts) implements Round {
		}

		record NotApproved(String reason) implements Round {
		}

		/** No dice nada de la solución: se corre otro trabajo de la misma vuelta. */
		record MachineFailure() implements Round {
		}
	}

	public enum Status {
		PASSED, NOT_PASSED, FAILED,
		/** Falta la segunda corrida de un control. */
		SECOND_ROUND,
		/** Las dos corridas para publicar usaron imágenes distintas: se repite la primera, una vez. */
		REPEAT_FIRST
	}

	/** @param reason solo con {@code NOT_PASSED} y {@code FAILED} */
	public record Verdict(Status status, String reason) {
	}

	/** Lee un trabajo terminado de la solución. */
	public static Round round(JobStatus status, Outcome outcome, String reason, List<PlanSuite> plan,
			List<SuiteResult> results, String image) {
		if (status != JobStatus.DONE && status != JobStatus.INFRA_FAILED) {
			throw new IllegalArgumentException("Un trabajo en " + status + " todavía no terminó.");
		}
		if (status == JobStatus.INFRA_FAILED
				|| (outcome == Outcome.REJECTED && CountCheck.KILLED_AFTER_START.equals(reason))) {
			return new Round.MachineFailure();
		}
		if (outcome != Outcome.COMPLETED) {
			return new Round.NotApproved(outcome == Outcome.REJECTED ? reason : outcome.name());
		}
		Map<String, SuiteResult> byId = new HashMap<>();
		for (SuiteResult result : results) {
			if (byId.put(result.suiteId(), result) != null) {
				return new Round.MachineFailure();
			}
		}
		Map<String, Integer> counts = new LinkedHashMap<>();
		for (PlanSuite suite : plan) {
			SuiteResult result = byId.get(suite.id());
			// Una salteada no aprueba: corrió menos de las que hay, y nadie llegaría a 100.
			if (result == null || result.reason() != null || result.totalTests() < 1
					|| result.passedTests() != result.totalTests()) {
				return new Round.NotApproved(NOT_ALL_PASSED);
			}
			counts.put(suite.id(), result.totalTests());
		}
		// Sin imagen no se sabe con qué corrió: un worker viejo, o una falla.
		return image == null ? new Round.MachineFailure() : new Round.Approved(image, Map.copyOf(counts));
	}

	/**
	 * Las dos corridas para publicar, las dos aprobadas (una que no aprueba ya deja {@code NOT_PASSED}).
	 *
	 * @param repeated si {@code first} ya es la repetición por cambio de imagen
	 */
	public static Verdict publish(Round.Approved first, Round.Approved second, boolean repeated) {
		if (!first.image().equals(second.image())) {
			return repeated ? new Verdict(Status.FAILED, IMAGE_CHANGED) : new Verdict(Status.REPEAT_FIRST, null);
		}
		return first.counts().equals(second.counts()) ? new Verdict(Status.PASSED, null)
				: new Verdict(Status.NOT_PASSED, UNSTABLE_TEST_COUNT);
	}

	/** Un control: con la primera aprobada alcanza; desaprobada, decide la segunda. {@code round} es 1 o 2. */
	public static Verdict control(int round, Round result) {
		return switch (result) {
			case Round.Approved approved -> new Verdict(Status.PASSED, null);
			case Round.NotApproved notApproved -> round == 1 ? new Verdict(Status.SECOND_ROUND, null)
					: new Verdict(Status.NOT_PASSED, notApproved.reason());
			case Round.MachineFailure failure ->
				throw new IllegalArgumentException("Una falla de la máquina se reintenta: no decide el control.");
		};
	}
}
