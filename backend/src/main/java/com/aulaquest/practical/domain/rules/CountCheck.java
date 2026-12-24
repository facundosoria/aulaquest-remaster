package com.aulaquest.practical.domain.rules;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import com.aulaquest.grading.spi.JobStatus;
import com.aulaquest.grading.spi.Outcome;
import com.aulaquest.grading.spi.SuiteResult;

/**
 * Qué hacer con la corrección de una entrega, comparando cuántas pruebas corrieron con las que corrió la solución del
 * docente ({@code grading-confianza/plan.md}, "practical: comparar"). Es la tabla de esa sección, fila por fila y en
 * ese orden; la primera que vale, decide.
 *
 * <p>El 0 necesita confirmación y el puntaje no: una cantidad igual alcanza; una distinta solo saca puntos con una
 * prueba de la solución <b>reciente</b> que difiera. Reciente: misma imagen, mismo día (en UTC, la hora del contenedor)
 * y empezada hasta {@link #RECENT} antes que la entrega, o después.
 *
 * <p>Una corrida tiene un día solo si empezó y terminó en el mismo: las pruebas corren en algún momento del medio, y si
 * cambia el día no se sabe en cuál. Una prueba de la solución que lo cruza no se compara; una entrega que lo cruza nunca
 * queda en 0 por cantidad: se corre de nuevo, y sin trabajos la mira el docente.
 */
public final class CountCheck {

	public static final Duration RECENT = Duration.ofMinutes(60);
	/** El motivo con el que el worker dice que su corredor murió (n.º 484). */
	public static final String KILLED_AFTER_START = "KILLED_AFTER_START";

	private CountCheck() {
	}

	/**
	 * El trabajo de la entrega que terminó. {@code startedAt} es cuando lo tomó el worker y {@code finishedAt} cuando
	 * terminó, las dos con la hora del servidor ({@code GradingJobView}), no con lo que diga el worker.
	 */
	public record Run(JobStatus status, Outcome outcome, String reason, List<SuiteResult> suites, String image,
			Instant startedAt, Instant finishedAt) {

		public Run {
			suites = suites == null ? List.of() : List.copyOf(suites);
		}
	}

	/**
	 * Una prueba de la solución que aprobó, para la misma versión del contenido.
	 *
	 * @param startedAt  cuando empezó el trabajo que dio las cantidades
	 * @param finishedAt cuando terminó ese trabajo, con la hora del servidor
	 * @param counts     cuántas pruebas hubo en cada suite
	 */
	public record Passed(String image, Instant startedAt, Instant finishedAt, Map<String, Integer> counts) {

		public Passed {
			Objects.requireNonNull(image);
			Objects.requireNonNull(startedAt);
			Objects.requireNonNull(finishedAt);
			counts = Map.copyOf(counts);
		}
	}

	/** El control que la entrega esperó y ya terminó. */
	public sealed interface Waited {

		record Approved(Passed run) implements Waited {
		}

		/** Terminó sin aprobar, las dos vueltas. */
		record NotPassed() implements Waited {
		}

		/** No se pudo correr. */
		record Failed() implements Waited {
		}
	}

	public enum FailReason {
		KILLED_AFTER_START, GRADER_FAILED, UNSTABLE_TEST_COUNT, REFERENCE_NOT_PASSING, REFERENCE_NOT_AVAILABLE,
		REFERENCE_NOT_COMPARABLE,
		/**
		 * La corrida con el último trabajo cruzó la medianoche UTC (no hace falta que cruzaran las anteriores): la mira el
		 * docente.
		 */
		DAY_CHANGED_WHILE_RUNNING
	}

	public sealed interface Decision {

		/**
		 * La nota de siempre: las suites del resultado, sin sacar ninguna.
		 *
		 * @param expected las cantidades con las que coincidió; vacío si no se comparó
		 */
		record UsualGrade(Map<String, Integer> expected) implements Decision {
		}

		/** Las suites de {@code zeroed} valen 0; el resto, la nota de siempre. */
		record Zero(Set<String> zeroed, Map<String, Integer> expected) implements Decision {
		}

		/** Falló la máquina: otro trabajo de la entrega. */
		record Retry() implements Decision {
		}

		/** Correr de nuevo la entrega, con el trabajo siguiente, y dejar de esperar la prueba que esperó. */
		record RunAgain() implements Decision {
		}

		/** Esperar un control de la solución. */
		record WaitControl() implements Decision {
		}

		/** La entrega queda sin nota. */
		record Fail(FailReason reason) implements Decision {
		}
	}

	/**
	 * @param run      el trabajo terminado ({@code DONE} o {@code INFRA_FAILED})
	 * @param jobsLeft si a la entrega le quedan trabajos
	 * @param plan     las suites del contenido
	 * @param passed   las pruebas aprobadas de la misma versión, con la imagen que sea
	 * @param waited   el control que esperó, o {@code null} si no esperó ninguno
	 */
	public static Decision decide(Run run, boolean jobsLeft, List<PlanSuite> plan, List<Passed> passed, Waited waited) {
		// Fila 0: falló la máquina, o murió el corredor.
		if (run.status() == JobStatus.INFRA_FAILED) {
			return again(jobsLeft, FailReason.GRADER_FAILED);
		}
		if (run.status() != JobStatus.DONE) {
			throw new IllegalArgumentException("Un trabajo en " + run.status() + " todavía no terminó.");
		}
		if (run.outcome() == Outcome.REJECTED && KILLED_AFTER_START.equals(run.reason())) {
			return again(jobsLeft, FailReason.KILLED_AFTER_START);
		}
		// Fila 1: no terminó, o no suma nada.
		Map<String, Integer> summing = summing(run, plan);
		if (run.outcome() != Outcome.COMPLETED || summing.isEmpty()) {
			return new Decision.UsualGrade(Map.of());
		}
		// Fila 2: sin imagen no hay con qué comparar.
		if (run.image() == null) {
			return again(jobsLeft, FailReason.GRADER_FAILED);
		}
		List<Passed> sameImage = new ArrayList<>(passed);
		if (waited instanceof Waited.Approved approved) {
			sameImage.add(approved.run());
		}
		sameImage.removeIf(p -> !p.image().equals(run.image()) || crossesDays(p.startedAt(), p.finishedAt()));
		boolean crossed = crossesDays(run.startedAt(), run.finishedAt());
		// Una entrega que cruza no tiene día: ninguna prueba es de su día, ni reciente.
		List<Passed> sameDay = crossed ? List.of()
				: sameImage.stream().filter(p -> day(p.startedAt()).equals(day(run.startedAt()))).toList();
		List<Passed> recent = sameDay.stream()
				.filter(p -> !p.startedAt().isBefore(run.startedAt().minus(RECENT))).toList();
		List<Passed> nearest = nearest(sameImage, run.startedAt());
		List<Passed> nearestRecent = nearest(recent, run.startedAt());
		// Fila 3: coincide, entera, con la más cercana o con la reciente más cercana.
		for (List<Passed> candidates : List.of(nearest, nearestRecent)) {
			for (Passed candidate : candidates) {
				if (differing(summing, candidate).isEmpty()) {
					return new Decision.UsualGrade(candidate.counts());
				}
			}
		}
		// Fila 3b: la entrega cruzó el día y no coincide. Un control no sirve (nunca sería reciente): se corre de nuevo.
		if (crossed) {
			return jobsLeft ? new Decision.RunAgain() : new Decision.Fail(FailReason.DAY_CHANGED_WHILE_RUNNING);
		}
		if (!nearestRecent.isEmpty()) {
			// Fila 4: una suite que difiere también varía entre las aprobadas de ese día.
			Set<String> differing = new LinkedHashSet<>();
			nearestRecent.forEach(reference -> differing.addAll(differing(summing, reference)));
			if (differing.stream().anyMatch(suite -> varies(suite, sameDay))) {
				return new Decision.Fail(FailReason.UNSTABLE_TEST_COUNT);
			}
		}
		// Fila 5: el control que esperó no sirvió.
		if (waited instanceof Waited.NotPassed) {
			return new Decision.Fail(FailReason.REFERENCE_NOT_PASSING);
		}
		if (waited instanceof Waited.Failed) {
			return new Decision.Fail(FailReason.REFERENCE_NOT_AVAILABLE);
		}
		// Fila 6: hay una reciente y difiere. Las que quedan son iguales en las suites que difieren (fila 4).
		if (!nearestRecent.isEmpty()) {
			Passed reference = nearestRecent.getFirst();
			return new Decision.Zero(differing(summing, reference), reference.counts());
		}
		// Fila 7: no esperó ninguna, o la que esperó es de esta imagen y este día pero quedó vieja, o cruzó el día.
		if (waited == null) {
			return new Decision.WaitControl();
		}
		Passed approved = ((Waited.Approved) waited).run();
		if (approved.image().equals(run.image()) && (crossesDays(approved.startedAt(), approved.finishedAt())
				|| day(approved.startedAt()).equals(day(run.startedAt())))) {
			return new Decision.WaitControl();
		}
		// Fila 8: la que esperó es de otra imagen o de otro día.
		return jobsLeft ? new Decision.RunAgain() : new Decision.Fail(FailReason.REFERENCE_NOT_COMPARABLE);
	}

	private static Decision again(boolean jobsLeft, FailReason whenNone) {
		return jobsLeft ? new Decision.Retry() : new Decision.Fail(whenNone);
	}

	/**
	 * Las suites del plan que sumarían, con cuántas pruebas corrieron. Un resultado con una suite repetida no vale
	 * ({@link Score#of} no le pone nota), así que acá tampoco suma nada.
	 */
	private static Map<String, Integer> summing(Run run, List<PlanSuite> plan) {
		Map<String, SuiteResult> byId = new LinkedHashMap<>();
		for (SuiteResult result : run.suites()) {
			if (byId.put(result.suiteId(), result) != null) {
				return Map.of();
			}
		}
		Map<String, Integer> summing = new LinkedHashMap<>();
		for (PlanSuite suite : plan) {
			SuiteResult result = byId.get(suite.id());
			if (result != null && result.earned() != null && result.earned().signum() > 0 && result.max() != null
					&& result.max().signum() > 0) {
				summing.put(suite.id(), result.totalTests());
			}
		}
		return summing;
	}

	private static Set<String> differing(Map<String, Integer> summing, Passed reference) {
		Set<String> differing = new LinkedHashSet<>();
		summing.forEach((suite, total) -> {
			if (!total.equals(reference.counts().get(suite))) {
				differing.add(suite);
			}
		});
		return differing;
	}

	private static boolean varies(String suite, List<Passed> runs) {
		return runs.stream().map(run -> run.counts().get(suite)).distinct().count() > 1;
	}

	/**
	 * Las que empezaron más cerca de ese momento: más de una si empatan. La primera es siempre la misma, venga como venga
	 * la lista (la que empezó después; a igual hora, por sus cantidades): de ella sale la cantidad esperada.
	 */
	private static List<Passed> nearest(List<Passed> runs, Instant moment) {
		Duration shortest = runs.stream().map(p -> Duration.between(p.startedAt(), moment).abs())
				.min(Duration::compareTo).orElse(null);
		return runs.stream().filter(p -> Duration.between(p.startedAt(), moment).abs().equals(shortest))
				.sorted(Comparator.comparing(Passed::startedAt, Comparator.reverseOrder())
						.thenComparing(p -> new TreeMap<>(p.counts()).toString()))
				.toList();
	}

	private static boolean crossesDays(Instant start, Instant end) {
		return !day(start).equals(day(end));
	}

	private static LocalDate day(Instant moment) {
		return LocalDate.ofInstant(moment, ZoneOffset.UTC);
	}
}
