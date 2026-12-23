package com.aulaquest.grader.worker;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** El informe lo pudo escribir el alumno: lo que no es exactamente como el de la consola no se cuenta. */
class JunitReportTest {

	static final String PASS = "<testcase name=\"a()\" classname=\"T\"><system-out><![CDATA[x]]></system-out></testcase>";
	static final String FAIL = "<testcase name=\"b()\" classname=\"T\"><failure message=\"m\">t</failure></testcase>";
	static final String ERROR = "<testcase name=\"c()\" classname=\"T\"><error message=\"m\">t</error></testcase>";
	static final String SKIP = "<testcase name=\"d()\" classname=\"T\"><skipped>no</skipped></testcase>";

	@TempDir
	Path dir;

	/** Un informe como el de la consola 1.14.4, con los totales de lo que trae. */
	static String xml(String... cases) {
		String body = String.join("\n", cases);
		return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<testsuite name=\"JUnit Jupiter\" tests=\"" + cases.length
				+ "\" skipped=\"" + count(body, "<skipped") + "\" failures=\"" + count(body, "<failure")
				+ "\" errors=\"" + count(body, "<error") + "\" time=\"0.1\">\n<properties>\n"
				+ "<property name=\"a\" value=\"b\"/>\n</properties>\n" + body
				+ "\n<system-out><![CDATA[y]]></system-out>\n</testsuite>";
	}

	private static int count(String text, String part) {
		return (text.length() - text.replace(part, "").length()) / part.length();
	}

	private static Optional<JunitReport.Counts> read(String xml) {
		return JunitReport.read(xml.getBytes(UTF_8));
	}

	@Test
	void cuenta_aprobadas_rotas_y_salteadas() {
		assertThat(read(xml(PASS, FAIL, ERROR, SKIP))).contains(new JunitReport.Counts(4, 1, 2));
		assertThat(read(xml())).contains(new JunitReport.Counts(0, 0, 0));
	}

	@Test
	void lo_que_no_es_como_el_de_la_consola_no_se_cuenta() {
		String good = xml(PASS);
		for (String report : List.of("", "no es xml", good.substring(0, good.length() - 5),
				good.replace("testsuite", "testsuites"), good.replace("tests=\"1\"", "tests=\"2\""),
				good.replace("tests=\"1\"", ""), good.replace("skipped=\"0\"", "skipped=\"1\""),
				good.replace("failures=\"0\"", "failures=\"-0\""), good.replace("errors=\"0\"", "errors=\"1\""),
				xml(PASS, "<otra/>"), xml("<properties>" + PASS + "</properties>"), xml("<testcase><testcase/></testcase>"),
				// Dos resultados en un caso, con los totales del último.
				xml("<testcase><failure/><skipped/></testcase>").replace("failures=\"1\"", "failures=\"0\""))) {
			assertThat(read(report)).as(report).isEmpty();
		}
	}

	@Test
	void sin_dtd_ni_entidades() throws IOException {
		Path secret = Files.writeString(dir.resolve("secreto"), "credencial");
		String report = xml(PASS).replace("<![CDATA[x]]>", "&e;");
		for (String dtd : List.of("<!DOCTYPE testsuite [<!ENTITY e SYSTEM \"" + secret.toUri() + "\">]>",
				"<!DOCTYPE testsuite [<!ENTITY e \"x\">]>", "<!DOCTYPE testsuite SYSTEM \"" + secret.toUri() + "\">")) {
			assertThat(read(report.replace("?>\n", "?>\n" + dtd + "\n"))).as(dtd).isEmpty();
		}
		assertThat(read(xml(PASS).replace("?>\n", "?>\n<!DOCTYPE testsuite>\n"))).isEmpty();
	}

	@Test
	void hasta_cien_mil_pruebas() {
		assertThat(read(xml(Collections.nCopies(JunitReport.MAX_TESTS, "<testcase/>").toArray(String[]::new))))
				.isPresent();
		assertThat(read(xml(Collections.nCopies(JunitReport.MAX_TESTS + 1, "<testcase/>").toArray(String[]::new))))
				.isEmpty();
	}
}
