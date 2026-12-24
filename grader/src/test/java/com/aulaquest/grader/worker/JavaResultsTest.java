package com.aulaquest.grader.worker;

import static com.aulaquest.grader.worker.JunitReportTest.ERROR;
import static com.aulaquest.grader.worker.JunitReportTest.FAIL;
import static com.aulaquest.grader.worker.JunitReportTest.PASS;
import static com.aulaquest.grader.worker.JunitReportTest.SKIP;
import static com.aulaquest.grader.worker.JunitReportTest.xml;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import com.aulaquest.grader.container.ContainerException;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerRun.Ending;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;
import com.aulaquest.grader.job.Result.Outcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Lo que escribe el corredor, y lo que un alumno puede escribir haciéndose pasar por él. Sin Docker. */
class JavaResultsTest {

	private static final Job JOB = World.job(new Job.Limits(1, 32, 60, 256), "{\"schema\":1,\"stripComponents\":1,"
			+ "\"suites\":[" + planned("uno", 10) + "," + planned("dos", 3) + "]}");

	@TempDir
	Path dir;

	private static String planned(String id, int points) {
		return "{\"id\":\"" + id + "\",\"selectors\":[\"T\"],\"timeoutSeconds\":30,\"points\":" + points + "}";
	}

	/** La línea de una suite entera: con su "whole" detrás, como la escribe el corredor. */
	private static String suite(String id, String status, String xml) {
		return cut(id, status, xml) + "\n\ngrader1 whole " + id;
	}

	private static String cut(String id, String status, String xml) {
		return "grader1 suite " + id + " " + status + " "
				+ (xml == null ? "-" : Base64.getEncoder().encodeToString(xml.getBytes(UTF_8)));
	}

	/** La salida como la escribe el corredor: un salto antes y otro después de cada línea. */
	private static String out(String... lines) {
		StringBuilder out = new StringBuilder();
		for (String line : lines) {
			out.append('\n').append(line).append('\n');
		}
		return out.toString();
	}

	private static Result read(Ending ending, int exit, String stdout) throws ContainerException {
		return new JavaCorridor().result(JOB, new ContainerRun(ending, exit, stdout, "traza de la prueba", true, 0));
	}

	private static Result read(String... lines) throws ContainerException {
		return read(Ending.EXITED, 0, out(lines));
	}

	private static final String ALL = suite("uno", "0", xml(PASS, PASS));
	private static final String TWO = suite("dos", "0", xml(PASS));

	private static BigDecimal points(String value) {
		return new BigDecimal(value);
	}

	private static void approvesNothing(Result result) {
		assertThat(result.outcome()).isEqualTo(Outcome.REJECTED);
		assertThat(result.reason()).isEqualTo("INCOMPLETE_OUTPUT");
		assertThat(result.suites()).isEmpty();
	}

	private static Result.Suite first(Result result) {
		return result.suites().getFirst();
	}

	@Test
	void puntos_en_proporcion_a_las_pruebas_aprobadas() throws Exception {
		Result result = read("grader1 compiled", suite("uno", "1", xml(PASS, FAIL, ERROR, SKIP)), TWO,
				"grader1 end 2");

		assertThat(result.outcome()).isEqualTo(Outcome.COMPLETED);
		assertThat(result.reason()).isNull();
		assertThat(result.suites()).extracting(Result.Suite::suiteId, Result.Suite::earned, Result.Suite::max,
				Result.Suite::passedTests, Result.Suite::totalTests).containsExactly(
						tuple("uno", points("2.50"), points("10.00"), 1, 4),
						tuple("dos", points("3.00"), points("3.00"), 1, 1));
		// La salida cruda lleva los informes y la de error cita las pruebas: nada de eso va en la del alumno.
		assertThat(result.stdout()).isNull();
		assertThat(result.stderr()).isEqualTo("traza de la prueba");
	}

	@Test
	void casi_todas_no_redondea_a_todas() throws Exception {
		List<String> cases = new ArrayList<>(java.util.Collections.nCopies(1999, PASS));
		cases.add(FAIL);

		Result result = read(suite("uno", "1", xml(cases.toArray(String[]::new))), TWO, "grader1 end 2");

		assertThat(first(result).earned()).isEqualTo(points("9.99"));
	}

	@Test
	void si_falta_la_linea_de_una_suite_no_suma_ninguna() throws Exception {
		approvesNothing(read("grader1 compiled", ALL, "grader1 end 2"));
		approvesNothing(read(ALL, "grader1 end 1"));
		approvesNothing(read(ALL, TWO));
		approvesNothing(read(ALL, "grader1 end 2"));
		approvesNothing(read("grader1 end 2"));
		approvesNothing(read(""));
		// La que se perdió no la reemplaza una falsa anterior de otra suite ni una repetida.
		approvesNothing(read(TWO, ALL, ALL, "grader1 end 2"));
	}

	@Test
	void lo_que_sobra_se_repite_o_llega_desordenado_no_mejora() throws Exception {
		approvesNothing(read(TWO, ALL, "grader1 end 2"));
		approvesNothing(read(ALL, ALL, "grader1 end 2"));
		approvesNothing(read(ALL, TWO, "grader1 end 2", "algo"));
		approvesNothing(read(ALL, "algo", TWO, "grader1 end 2"));
		approvesNothing(read(ALL, TWO, "grader1 end 3"));
		approvesNothing(read(ALL, TWO, "grader1 end 2 "));
		approvesNothing(read(ALL, TWO, "grader1 end 02"));
		approvesNothing(read(ALL + " x", TWO, "grader1 end 2"));
		approvesNothing(read(ALL, TWO.replace("grader1", "grader2"), "grader1 end 2"));
		approvesNothing(read(ALL, suite("tres", "0", xml(PASS)), "grader1 end 2"));
		approvesNothing(read(ALL, suite("dos", "00", xml(PASS)), "grader1 end 2"));
		approvesNothing(read(ALL, suite("dos", "bien", xml(PASS)), "grader1 end 2"));

		// Lo que alguien haya escrito antes del bloque del corredor no se mira.
		Result result = read(suite("uno", "0", xml(PASS)), "grader1 end 2", suite("uno", "1", xml(FAIL)), TWO,
				"grader1 end 2");

		assertThat(first(result).earned()).isEqualTo(points("0.00"));
	}

	@Test
	void con_las_clases_andando_estas_salidas_son_del_alumno() throws Exception {
		for (int exit : new int[] { 1, 129, 130, 134, 135, 138 }) {
			approvesNothing(read(Ending.EXITED, exit, out("grader1 compiled", ALL, TWO, "grader1 end 2")));
		}
	}

	@Test
	void las_demas_salidas_no_dejan_resultado() {
		for (int exit : new int[] { 2, 64, 70, 137, 139, 143, 255 }) {
			assertThatThrownBy(() -> read(Ending.EXITED, exit, out("grader1 compiled", ALL, TWO, "grader1 end 2")))
					.as("%d", exit).isInstanceOf(ContainerException.class);
		}
		// Sin "compiled" no corrió nada del alumno, salga como salga. Tampoco vale una línea que lo nombre de paso.
		for (String stdout : List.of("", out("x grader1 compiled"), out("grader1 compiled x"))) {
			for (int exit : new int[] { 1, 130, 137 }) {
				assertThatThrownBy(() -> read(Ending.EXITED, exit, stdout)).as("%d %s", exit, stdout)
						.isInstanceOf(ContainerException.class);
			}
		}
	}

	@Test
	void el_plazo_y_el_aviso_de_docker() throws Exception {
		Result late = read(Ending.TIMED_OUT, -1, out(ALL, TWO, "grader1 end 2"));
		Result memory = read(Ending.OOM_KILLED, 137, "");

		assertThat(late.outcome()).isEqualTo(Outcome.TIMEOUT);
		assertThat(memory.outcome()).isEqualTo(Outcome.MEMORY_LIMIT);
		assertThat(late.suites()).isEmpty();
		assertThat(memory.suites()).isEmpty();
	}

	@Test
	void como_termino_cada_suite() throws Exception {
		for (String[] expected : new String[][] { { "TIMEOUT", "TIMEOUT" }, { "OOM", "MEMORY_LIMIT" },
				{ "3", "MEMORY_LIMIT" }, { "ERROR", "COMPLETED" }, { "2", "COMPLETED" }, { "137", "COMPLETED" } }) {
			Result result = read(suite("uno", expected[0], xml(PASS, FAIL)), TWO, "grader1 end 2");

			assertThat(result.outcome().name()).as(expected[0]).isEqualTo(expected[1]);
			assertThat(first(result).earned()).as(expected[0]).isEqualTo(points("0.00"));
			assertThat(result.suites().get(1).earned()).isEqualTo(points("3.00"));
		}
		// Sin memoria gana a fuera de tiempo, en cualquier orden.
		assertThat(read(suite("uno", "OOM", null), suite("dos", "TIMEOUT", null), "grader1 end 2").outcome())
				.isEqualTo(Outcome.MEMORY_LIMIT);
		assertThat(read(suite("uno", "TIMEOUT", null), suite("dos", "OOM", null), "grader1 end 2").outcome())
				.isEqualTo(Outcome.MEMORY_LIMIT);
	}

	@Test
	void por_que_no_se_corrio_nada() throws Exception {
		Result compile = read("grader1 failed COMPILE", "grader1 end 0");
		assertThat(compile.outcome()).isEqualTo(Outcome.COMPLETED);
		assertThat(compile.suites()).extracting(Result.Suite::suiteId, Result.Suite::earned).containsExactly(
				tuple("uno", points("0.00")), tuple("dos", points("0.00")));
		assertThat(read("grader1 failed OOM", "grader1 end 0").outcome()).isEqualTo(Outcome.MEMORY_LIMIT);
		for (String reason : List.of("PLAN_UNKNOWN_CLASS", "FORBIDDEN_PACKAGE", "CLASSES_TOO_LARGE")) {
			assertThat(read("grader1 failed " + reason, "grader1 end 0").reason()).isEqualTo(reason);
		}
		Result shadows = read("grader1 failed SHADOWS_TEST_NAME Math", "grader1 end 0");
		assertThat(shadows.reason()).isEqualTo("SHADOWS_TEST_NAME");
		assertThat(shadows.stdout()).isEqualTo("Math");
		for (String name : List.of("<b>", "a b", "a\u0001b", "a".repeat(201))) {
			assertThat(read("grader1 failed SHADOWS_TEST_NAME " + name, "grader1 end 0").stdout()).isNull();
		}
		approvesNothing(read("grader1 failed OTRA", "grader1 end 0"));
		approvesNothing(read("grader1 end 0"));
		approvesNothing(read("failed COMPILE", "grader1 end 0"));
		assertThatThrownBy(() -> read(Ending.EXITED, 1, out("grader1 failed COMPILE", "grader1 end 0")))
				.isInstanceOf(ContainerException.class);
	}

	private static void worthNothing(String status, String report) throws ContainerException {
		Result.Suite suite = first(read(suite("uno", status, report), TWO, "grader1 end 2"));

		assertThat(suite.earned()).as(report).isEqualTo(points("0.00"));
		assertThat(suite.passedTests()).isZero();
		assertThat(suite.totalTests()).isZero();
	}

	@Test
	void sin_un_informe_que_coincida_con_la_salida_vale_cero() throws Exception {
		worthNothing("0", "no es xml");
		worthNothing("0", null);
		// La salida de la consola y el informe tienen que decir lo mismo.
		worthNothing("0", xml(PASS, FAIL));
		worthNothing("1", xml(PASS));
		worthNothing("0", xml());
		for (String encoded : List.of("!", "%%%", "QQ==QQ==")) {
			Result result = read("grader1 suite uno 0 " + encoded, "grader1 whole uno", TWO, "grader1 end 2");
			assertThat(first(result).earned()).isEqualTo(points("0.00"));
		}
	}

	@Test
	void sin_constancia_de_que_la_suite_corrio_entera_vale_cero() throws Exception {
		Result result = read(cut("uno", "0", xml(PASS, PASS)), TWO, "grader1 end 2");

		assertThat(result.suites()).extracting(Result.Suite::earned).containsExactly(points("0.00"), points("3.00"));
		assertThat(result.stderr()).contains("la suite uno vale 0", "contenedores").doesNotContain("la suite dos");
		// Ni escrita antes del bloque, ni con el id de otra, ni fuera de su lugar.
		String forged = "grader1 whole uno";
		assertThat(first(read(forged, cut("uno", "0", xml(PASS)), TWO, "grader1 end 2")).earned())
				.isEqualTo(points("0.00"));
		approvesNothing(read(cut("uno", "0", xml(PASS)), "grader1 whole dos", TWO, "grader1 end 2"));
		approvesNothing(read(ALL, forged, TWO, "grader1 end 2"));
		approvesNothing(read(ALL, TWO, forged, "grader1 end 2"));
	}

	@Test
	void el_docente_puede_saber_que_un_informe_no_entro() throws Exception {
		Result big = read("grader1 suite uno 0 !", "grader1 whole uno", TWO, "grader1 end 2");

		assertThat(big.stderr()).startsWith("traza de la prueba").contains("la suite uno vale 0", "3 MiB")
				.doesNotContain("la suite dos");
		assertThat(big.stdout()).isNull();
		assertThat(read(ALL, TWO, "grader1 end 2").stderr()).isEqualTo("traza de la prueba");
	}

	/** El tope es el del corredor ({@code Runner.MAX_REPORT_BYTES}): con menos, un informe que él manda se perdería. */
	@Test
	void un_informe_de_3_mib_justos_se_lee() throws Exception {
		String small = xml(PASS).replace("<![CDATA[x]]>", "");
		String full = xml(PASS).replace("<![CDATA[x]]>", "x".repeat(3 * 1024 * 1024 - small.getBytes(UTF_8).length));

		Result result = read(suite("uno", "0", full), TWO, "grader1 end 2");

		assertThat(first(result).passedTests()).isEqualTo(1);
	}

	@Test
	void los_informes_tienen_tope_entre_todos() throws Exception {
		String half = xml(PASS).replace("<![CDATA[x]]>", "x".repeat(JavaResults.MAX_REPORT_BYTES / 2));

		Result result = read(suite("uno", "0", half), suite("dos", "0", half), "grader1 end 2");

		assertThat(result.suites()).extracting(Result.Suite::passedTests).containsExactly(1, 0);
	}

	@Test
	void en_el_ciclo_lo_incompleto_se_manda_y_la_senal_no() throws Exception {
		World world = new World(dir);
		try {
			JavaCorridor corridor = new JavaCorridor();
			JobCycle.End incomplete = world
					.cycle(spec -> new ContainerRun(Ending.EXITED, 0, out(ALL, "grader1 end 2"), "", false, 0), corridor)
					.run(JOB, 0, time -> false);
			JobCycle.End signal = world.cycle(spec -> new ContainerRun(Ending.EXITED, 137, "", "", false, 0), corridor)
					.run(JOB, 0, time -> false);

			assertThat(incomplete).isEqualTo(JobCycle.End.DONE);
			assertThat(signal).isEqualTo(JobCycle.End.FAILED);
			assertThat(world.submitted).singleElement().extracting(Result::reason).isEqualTo("INCOMPLETE_OUTPUT");
		} finally {
			world.folders.close();
		}
	}

	private static Result readContract2(int exit, String... lines) throws ContainerException {
		Job job = new Job(JOB.jobId(), JOB.lease(), JOB.leaseExpiresAt(), JOB.profile(), JOB.limits(), JOB.runPlan(), 2);
		return new JavaCorridor().result(job, new ContainerRun(Ending.EXITED, exit, out(lines), "traza", false, 0));
	}

	/** Criterio 7 de {@code grading-confianza}. */
	@Test
	void una_suite_que_no_se_conto_dice_por_que() throws Exception {
		String passes = xml(PASS);
		String huge = xml(PASS).replace("<![CDATA[x]]>", "x".repeat(JavaResults.MAX_REPORT_BYTES));
		for (String[] expected : new String[][] {
				{ cut("uno", "TIMEOUT", null), "TIMEOUT" }, { cut("uno", "OOM", null), "OUT_OF_MEMORY" },
				{ cut("uno", "3", null), "OUT_OF_MEMORY" }, { cut("uno", "ERROR", null), "NOT_RUN" },
				{ cut("uno", "137", null), "BAD_REPORT" }, { suite("uno", "0", null), "BAD_REPORT" },
				{ suite("uno", "2", xml()), "NO_TESTS" }, { suite("uno", "0", xml()), "NO_TESTS" },
				{ cut("uno", "2", xml()), "NOT_WHOLE" }, { cut("uno", "0", passes), "NOT_WHOLE" },
				{ "grader1 suite uno 0 !\n\ngrader1 whole uno", "REPORT_TOO_LARGE" },
				{ suite("uno", "0", huge), "REPORT_TOO_LARGE" },
				{ "grader1 suite uno 0 ???\n\ngrader1 whole uno", "BAD_REPORT" },
				{ suite("uno", "0", "no es xml"), "BAD_REPORT" }, { suite("uno", "0", xml(FAIL)), "BAD_REPORT" } }) {
			Result result = readContract2(0, expected[0], TWO, "grader1 end 2");

			assertThat(result.suites()).extracting(Result.Suite::reason).as(expected[0].lines().findFirst().get()
					.substring(0, 20) + " " + expected[1]).containsExactly(expected[1], null);
		}
		// Contada, aunque ninguna prueba pase: sin motivo.
		assertThat(readContract2(0, suite("uno", "1", xml(FAIL)), TWO, "grader1 end 2").suites())
				.extracting(Result.Suite::reason).containsOnlyNulls();
		assertThat(readContract2(0, "grader1 failed COMPILE", "grader1 end 0").suites())
				.extracting(Result.Suite::reason).containsExactly("COMPILE", "COMPILE");
	}

	/** Criterio 41 de {@code grading-confianza}, la parte del worker. */
	@Test
	void morir_despues_de_compiled_con_una_salida_de_la_lista_se_dice() throws Exception {
		for (int exit : new int[] { 133, 137, 142, 143, 152, 172, 192 }) {
			Result result = readContract2(exit, "grader1 compiled", ALL, TWO, "grader1 end 2");

			assertThat(result.outcome()).as("%d", exit).isEqualTo(Outcome.REJECTED);
			assertThat(result.reason()).isEqualTo("KILLED_AFTER_START");
			assertThat(result.suites()).isEmpty();
			assertThatThrownBy(() -> readContract2(exit, "grader1 failed OOM")).as("%d antes de compiled", exit)
					.isInstanceOf(ContainerException.class);
		}
		for (int exit : new int[] { 2, 70, 132, 136, 139, 151, 193, 255 }) {
			assertThatThrownBy(() -> readContract2(exit, "grader1 compiled")).as("%d", exit)
					.isInstanceOf(ContainerException.class);
		}
		assertThat(readContract2(1, "grader1 compiled").reason()).isEqualTo("INCOMPLETE_OUTPUT");
	}
}
