package com.aulaquest.grader.runner;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * La tabla con la que la consola de JUnit termina una corrida. El informe XML no dice cuántas pruebas faltan cuando un
 * contenedor ({@code @MethodSource}, {@code @TestFactory}, {@code @BeforeAll}) falla, se aborta o se saltea; esta tabla
 * sí cuenta esos contenedores. La suite corre en la misma salida: vale solo si hay una tabla y una sola, entera.
 */
final class ConsoleSummary {

	/** Las filas, en el orden en que las escribe la consola 1.14.4. */
	private static final List<String> ROWS = List.of("containers found", "containers skipped", "containers started",
			"containers aborted", "containers successful", "containers failed", "tests found", "tests skipped",
			"tests started", "tests aborted", "tests successful", "tests failed");
	private static final Pattern ROW = Pattern.compile("\\[ *([0-9]{1,9}) ([a-z]+ [a-z]+) *]");
	private static final String TITLE = "[0-9]{1,9} containers found";

	private ConsoleSummary() {
	}

	/** Si consta que ningún contenedor de pruebas falló, se abortó ni se salteó. */
	static boolean whole(String output) {
		List<String> lines = output.lines().toList();
		int first = -1;
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).contains("containers found") && lines.get(i).replaceAll("[\\[\\]]", "").strip()
					.replaceAll(" +", " ").matches(TITLE)) {
				if (first >= 0) {
					return false;
				}
				first = i;
			}
		}
		if (first < 0 || lines.size() - first < ROWS.size()) {
			return false;
		}
		for (int i = 0; i < ROWS.size(); i++) {
			Matcher row = ROW.matcher(lines.get(first + i).strip());
			if (!row.matches() || !row.group(2).equals(ROWS.get(i))) {
				return false;
			}
			boolean mustBeZero = ROWS.get(i).equals("containers skipped") || ROWS.get(i).equals("containers aborted")
					|| ROWS.get(i).equals("containers failed");
			if (mustBeZero && !row.group(1).equals("0")) {
				return false;
			}
		}
		return true;
	}
}
