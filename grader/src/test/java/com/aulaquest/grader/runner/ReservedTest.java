package com.aulaquest.grader.runner;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Qué nombres de clase quedan prohibidos, según el jar de la consola y los módulos del JDK. */
class ReservedTest {

	@TempDir
	Path dir;

	/** Un jar con los paquetes de la consola de verdad que importan acá. Las entradas van vacías. */
	static Path console(Path jar) throws IOException {
		try (var out = new JarOutputStream(Files.newOutputStream(jar))) {
			for (String name : List.of("org/junit/jupiter/api/Test.class", "junit/framework/TestCase.class",
					"org/opentest4j/AssertionFailedError.class", "org/apiguardian/api/API.class",
					"org/hamcrest/MatcherAssert.class", "META-INF/versions/9/org/nueve/api/Nueve.class")) {
				out.putNextEntry(new ZipEntry(name));
			}
		}
		return jar;
	}

	private Reserved reserved() throws IOException {
		return Reserved.of(console(dir.resolve("junit.jar")));
	}

	@Test
	void el_nombre_de_un_paquete_de_la_consola_o_de_su_comienzo() throws IOException {
		assertThat(List.of("org.class", "junit.class", "org/hamcrest.class", "org/hamcrest$MatcherAssert.class",
				"org/junit.class", "org/junit/jupiter.class", "junit/framework.class", "org/nueve.class",
				"org/nueve/api$X.class")).allMatch(reserved()::forbids);
	}

	@Test
	void el_de_un_paquete_del_jdk_o_de_su_comienzo() throws IOException {
		// Ninguno está en el jar: salen de los módulos.
		assertThat(List.of("java.class", "javax.class", "com.class", "jdk.class", "sun.class", "javax/crypto.class",
				"javax/script.class", "javax/swing.class", "org/w3c.class", "org/w3c$dom.class", "org/xml/sax.class"))
				.allMatch(reserved()::forbids);
	}

	@Test
	void adentro_de_un_paquete_de_la_consola() throws IOException {
		assertThat(List.of("org/junit/Fake.class", "org/junit/jupiter/api/Otra.class", "junit/framework/Fake.class",
				"org/hamcrest/propio/Fake.class")).allMatch(reserved()::forbids);
	}

	@Test
	void los_nombres_parecidos_de_una_entrega_pasan() throws IOException {
		assertThat(List.of("Hamcrest.class", "Org.class", "Calculadora$org.class", "org/miapp/Cosa.class",
				"org/miapp/hamcrest.class", "org/hamcrestito.class", "javax/cryptografia.class", "dominio/crypto.class",
				"com/acme/Cosa.class", "$Raro.class", "org/$hamcrest.class")).noneMatch(reserved()::forbids);
	}
}
