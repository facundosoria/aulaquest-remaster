package com.aulaquest.grader.worker;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import com.aulaquest.grader.container.ContainerException;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerSpec;
import com.aulaquest.grader.job.Result;

/**
 * Lee lo que escribió {@code runner.Runner} y arma el resultado. Todo es texto que el alumno pudo escribir: vale solo
 * el bloque final, exacto, que el corredor escribe con las suites terminadas y sus procesos muertos
 * ({@code PLAN.md} §11 n.º 392 y 480 a 483). Lo que antes haya en la salida no se mira. Ante la duda, cero.
 */
final class JavaResults {

	/** Lo mismo que {@code runner.Runner.MAX_REPORT_BYTES}: todos los informes juntos. */
	static final int MAX_REPORT_BYTES = 3 * 1024 * 1024;
	static final String INCOMPLETE = "INCOMPLETE_OUTPUT";

	private static final String MARK = "grader1 ";
	private static final String BAD_REPORT = "BAD_REPORT";
	private static final String NOT_WHOLE = "NOT_WHOLE";
	/**
	 * Las salidas que puede causar el alumno con su código andando: el corredor muerto por un error (1) o por una señal
	 * que la máquina no manda al apagarse (HUP, INT, ABRT o SEGV, BUS, USR1). Ninguna otra deja resultado: tampoco
	 * 137 ni 143, ni el 70 con que el corredor dice que falló la máquina.
	 */
	private static final List<Integer> STUDENT_EXITS = List.of(1, 129, 130, 134, 135, 138);
	/**
	 * Las otras que puede causar el alumno ({@code PLAN.md} §11 n.º 484), que no dejan resultado porque también las da
	 * la máquina. A un monolito que entiende {@code KILLED_AFTER_START} se le dice: no las cobra y no corre sin fin.
	 */
	private static final List<Integer> KILLED_EXITS = IntStream
			.concat(IntStream.of(133, 137, 142, 143), IntStream.rangeClosed(152, 192)).boxed().toList();
	static final String KILLED = "KILLED_AFTER_START";
	private static final Pattern STATUS = Pattern.compile("TIMEOUT|OOM|ERROR|0|[1-9][0-9]{0,2}");
	private static final Pattern SHADOW = Pattern.compile("[\\p{L}\\p{N}_$.]{1,200}");
	private static final List<String> REJECTIONS = List.of("PLAN_UNKNOWN_CLASS", "FORBIDDEN_PACKAGE",
			"CLASSES_TOO_LARGE");

	/** Una suite del plan de corrida. */
	record Planned(String id, int points) {
	}

	private JavaResults() {
	}

	/**
	 * @param takesKilled el monolito entiende {@code KILLED_AFTER_START}
	 * @throws ContainerException el corredor salió mal y no se le puede cargar al alumno: no se manda nada y el
	 *                            trabajo se vuelve a correr
	 */
	static Result read(List<Planned> plan, ContainerRun run, boolean takesKilled) throws ContainerException {
		if (run.ending() == ContainerRun.Ending.TIMED_OUT) {
			return result(Result.Outcome.TIMEOUT, List.of(), run.stderr());
		}
		if (run.ending() == ContainerRun.Ending.OOM_KILLED) {
			return result(Result.Outcome.MEMORY_LIMIT, List.of(), run.stderr());
		}
		if (run.exitCode() != 0) {
			// Antes de "compiled" no corrió nada del alumno: lo que falle ahí es de la máquina o de la imagen.
			boolean running = ("\n" + run.stdout()).contains("\n" + ContainerSpec.COMPILED + "\n");
			if (running && STUDENT_EXITS.contains(run.exitCode())) {
				return rejected(INCOMPLETE, null, run);
			}
			if (running && takesKilled && KILLED_EXITS.contains(run.exitCode())) {
				return rejected(KILLED, null, run);
			}
			throw new ContainerException("el corredor salió con " + run.exitCode());
		}
		List<String> tail = tail(run.stdout(), 2 * plan.size() + 1);
		String last = tail.isEmpty() ? "" : tail.getLast();
		if (last.equals(MARK + "end 0") && tail.size() > 1) {
			return failed(plan, tail.get(tail.size() - 2), run);
		}
		if (!last.equals(MARK + "end " + plan.size())) {
			return rejected(INCOMPLETE, null, run);
		}
		// De abajo hacia arriba: detrás de cada suite puede ir su "whole", y solo ahí cuenta. Una línea igual escrita
		// por el alumno queda antes del bloque, nunca entre dos líneas del corredor.
		String[] lines = new String[plan.size()];
		boolean[] whole = new boolean[plan.size()];
		int at = tail.size() - 2;
		for (int i = plan.size() - 1; i >= 0; i--, at--) {
			if (at >= 0 && tail.get(at).equals(MARK + "whole " + plan.get(i).id())) {
				whole[i] = true;
				at--;
			}
			if (at < 0) {
				return rejected(INCOMPLETE, null, run);
			}
			lines[i] = tail.get(at);
		}
		Result.Outcome outcome = Result.Outcome.COMPLETED;
		List<Result.Suite> suites = new ArrayList<>();
		int budget = MAX_REPORT_BYTES;
		StringBuilder notes = new StringBuilder();
		for (int i = 0; i < plan.size(); i++) {
			Planned suite = plan.get(i);
			String[] words = lines[i].split(" ", -1);
			// Una por cada suite del plan y en su orden, que es como las escribe el corredor.
			if (words.length != 5 || !words[0].equals("grader1") || !words[1].equals("suite")
					|| !words[2].equals(suite.id()) || !STATUS.matcher(words[3]).matches()) {
				return rejected(INCOMPLETE, null, run);
			}
			String status = words[3];
			// 3 es la salida de una JVM sin heap (-XX:+ExitOnOutOfMemoryError).
			if (status.equals("OOM") || status.equals("3")) {
				outcome = Result.Outcome.MEMORY_LIMIT;
			} else if (status.equals("TIMEOUT") && outcome == Result.Outcome.COMPLETED) {
				outcome = Result.Outcome.TIMEOUT;
			}
			boolean ended = status.equals("0") || status.equals("1");
			byte[] report = ended ? decode(words[4], budget) : null;
			String lost = ended && report == null ? lost(words[4], budget) : null;
			budget -= report == null ? 0 : report.length;
			if (report == null && ended && !words[4].equals("-")) {
				note(notes, suite, "su informe no entra en los " + (MAX_REPORT_BYTES >> 20)
						+ " MiB que hay entre todas las suites (o llegó dañado): mensajes de falla más cortos lo evitan");
			}
			if (!whole[i] && report != null) {
				note(notes, suite, "no consta que hayan terminado todos sus contenedores de pruebas (alguno falló, se "
						+ "abortó o se salteó, o no se pudo leer el resumen de JUnit), y faltarían pruebas en la cuenta");
				report = null;
				lost = NOT_WHOLE;
			}
			suites.add(score(suite, status, report, lost != null ? lost : why(status, whole[i])));
		}
		return result(outcome, suites, run.stderr() + notes);
	}

	/** Para el docente: va al final de la salida de error, que es lo que se conserva al recortarla. */
	private static void note(StringBuilder notes, Planned suite, String why) {
		notes.append("\ngrader: la suite ").append(suite.id()).append(" vale 0: ").append(why).append('.');
	}

	/** El corredor no corrió ninguna suite y dijo por qué. */
	private static Result failed(List<Planned> plan, String line, ContainerRun run) {
		String prefix = MARK + "failed ";
		String reason = line.startsWith(prefix) ? line.substring(prefix.length()) : "";
		if (reason.equals("COMPILE")) {
			// Como el viejo: no compilar es una corrida terminada con todo en cero.
			return result(Result.Outcome.COMPLETED,
					plan.stream().map(suite -> score(suite, "ERROR", null, "COMPILE")).toList(), run.stderr());
		}
		if (reason.equals("OOM")) {
			return result(Result.Outcome.MEMORY_LIMIT, List.of(), run.stderr());
		}
		if (REJECTIONS.contains(reason)) {
			return rejected(reason, null, run);
		}
		String shadows = "SHADOWS_TEST_NAME";
		if (reason.startsWith(shadows + " ")) {
			String name = reason.substring(shadows.length() + 1);
			return rejected(shadows, SHADOW.matcher(name).matches() ? name : null, run);
		}
		return rejected(INCOMPLETE, null, run);
	}

	/** Puntos en proporción a las pruebas aprobadas, redondeando hacia abajo: casi todas no es todas. */
	private static Result.Suite score(Planned suite, String status, byte[] report, String lost) {
		BigDecimal max = BigDecimal.valueOf(suite.points()).setScale(2);
		JunitReport.Counts counts = report == null ? null : JunitReport.read(report).orElse(null);
		// La consola sale con 0 sin fallas y con 1 si hubo: un informe que dice otra cosa no es el de esa corrida.
		boolean unusable = counts != null && status.equals("0") != (counts.broken() == 0);
		if (counts == null || counts.total() == 0 || unusable) {
			String reason = report == null ? lost : counts != null && counts.total() == 0 ? "NO_TESTS" : BAD_REPORT;
			return new Result.Suite(suite.id(), BigDecimal.ZERO.setScale(2), max, 0, 0, reason);
		}
		BigDecimal earned = max.multiply(BigDecimal.valueOf(counts.passed()))
				.divide(BigDecimal.valueOf(counts.total()), 2, RoundingMode.DOWN);
		return new Result.Suite(suite.id(), earned, max, counts.passed(), counts.total());
	}

	/** Por qué una suite que no terminó con 0 ni con 1 no se cuenta. */
	private static String why(String status, boolean whole) {
		return switch (status) {
			case "TIMEOUT" -> "TIMEOUT";
			// 3 es la salida de una JVM sin heap.
			case "OOM", "3" -> "OUT_OF_MEMORY";
			case "ERROR" -> "NOT_RUN";
			// La consola sale con 2 sin ninguna prueba; si además un contenedor falló, lo que pasó es eso.
			case "2" -> whole ? "NO_TESTS" : NOT_WHOLE;
			default -> BAD_REPORT;
		};
	}

	/** Por qué no se puede leer el informe de una suite que terminó: {@code !} es que el corredor no lo pudo mandar. */
	private static String lost(String text, int budget) {
		boolean large = text.equals("!") || !text.equals("-") && text.length() > (budget + 2L) / 3 * 4;
		return large ? "REPORT_TOO_LARGE" : BAD_REPORT;
	}

	/** @return nulo si no hay informe, no es base64 o no entra en lo que queda */
	private static byte[] decode(String text, int budget) {
		if (text.length() > (budget + 2L) / 3 * 4) {
			return null;
		}
		try {
			byte[] bytes = Base64.getDecoder().decode(text);
			return bytes.length > budget ? null : bytes;
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** Las últimas líneas no vacías, sin partir toda la salida. */
	private static List<String> tail(String output, int count) {
		List<String> lines = new ArrayList<>(count);
		for (int end = output.length(); end > 0 && lines.size() < count;) {
			int start = output.lastIndexOf('\n', end - 1) + 1;
			if (start < end) {
				lines.add(output.substring(start, end));
			}
			end = start - 1;
		}
		return lines.reversed();
	}

	// La salida cruda lleva los informes, que citan las pruebas: no se manda. La de error queda para el docente.
	private static Result result(Result.Outcome outcome, List<Result.Suite> suites, String stderr) {
		return new Result(outcome, null, suites, null, stderr, 0);
	}

	private static Result rejected(String reason, String stdout, ContainerRun run) {
		return new Result(Result.Outcome.REJECTED, reason, List.of(), stdout, run.stderr(), 0);
	}
}
