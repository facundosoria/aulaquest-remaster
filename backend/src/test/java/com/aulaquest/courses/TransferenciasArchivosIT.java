package com.aulaquest.courses;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.infrastructure.files.SwitchableFiles;
import com.aulaquest.platform.infrastructure.files.SwitchableTransfers;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lo que solo se ve en la conexión, con pedidos a mano: que el permiso se mira antes de recibir el archivo, y que una
 * transferencia que pasó su tiempo se corta.
 */
@IntegrationTest
class TransferenciasArchivosIT {

	private static final byte[] PDF = "%PDF-1.7 apunte".getBytes(StandardCharsets.US_ASCII);

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final OrganizationSettings settings;
	private final JdbcTemplate jdbc;
	private final SwitchableFiles files;
	private final SwitchableTransfers transfers;
	private final int port;
	private AutoCloseable enabled;

	@Autowired
	TransferenciasArchivosIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, JdbcTemplate jdbc, SwitchableFiles files, SwitchableTransfers transfers,
			@LocalServerPort int port) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.settings = settings;
		this.jdbc = jdbc;
		this.files = files;
		this.transfers = transfers;
		this.port = port;
	}

	@BeforeEach
	void prender() {
		enabled = files.on();
	}

	@AfterEach
	void apagar() throws Exception {
		enabled.close();
	}

	@Test
	void a_quien_no_puede_subir_se_le_contesta_sin_esperar_el_archivo() throws IOException {
		TestOrganization escuela = organizations.create();
		Cursos cursos = new Cursos(accounts, settings, http);
		UUID section = section(cursos, escuela, cursos.cuenta(escuela, Role.PROFESSOR, "Titular").client());
		// Tiene el permiso de escribir material, y no es de esta cohorte: eso se sabe recién en el servicio.
		String deOtra = escuela.signIn(Role.PROFESSOR).accessToken();

		// Anuncia un archivo y no manda ni un byte.
		String respuesta = pedir("POST /api/v1/courses/sections/" + section + "/files?name=a.pdf&title=A", deOtra,
				"Content-Type: application/octet-stream\r\nContent-Length: 1000000\r\n");

		assertThat(respuesta).startsWith("HTTP/1.1 403");
	}

	@Test
	void una_subida_que_pasa_el_tiempo_maximo_no_deja_nada() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID section = section(new Cursos(accounts, settings, http), escuela, docente);
		long antes = enDisco();

		try (var vencidas = transfers.expired()) {
			subir(docente, section).expectStatus().isBadRequest();
		}

		assertThat(enDisco()).isEqualTo(antes);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM courses_content WHERE section_id = ?", Integer.class,
				section)).isZero();
		subir(docente, section).expectStatus().isCreated();
	}

	@Test
	void una_bajada_que_pasa_el_tiempo_maximo_cierra_la_conexion_sin_el_archivo() throws Exception {
		TestOrganization escuela = organizations.create();
		TestSession sesion = escuela.signIn(Role.PROFESSOR);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID section = section(new Cursos(accounts, settings, http), escuela, docente);
		UUID archivo = Cursos.id(subir(docente, section).expectStatus().isCreated());

		String respuesta;
		try (var vencidas = transfers.expired()) {
			// Lee hasta que el servidor cierra: si dejara la conexión abierta, vence la espera del socket.
			respuesta = pedir("GET /api/v1/courses/contents/" + archivo + "/file", sesion.accessToken(), "");
		}

		assertThat(respuesta).startsWith("HTTP/1.1 200").containsIgnoringCase("Connection: close");
		assertThat(respuesta.substring(respuesta.indexOf("\r\n\r\n") + 4)).isEmpty();
	}

	/** Todo lo que contesta el servidor hasta cerrar, o hasta el primer bloque si la conexión sigue abierta. */
	private String pedir(String line, String token, String headers) throws IOException {
		try (var socket = new Socket("localhost", port)) {
			socket.setSoTimeout(10_000);
			OutputStream out = socket.getOutputStream();
			out.write((line + " HTTP/1.1\r\nHost: localhost\r\nCookie: " + TestSession.ACCESS_COOKIE + "=" + token
					+ "\r\n" + headers + "\r\n").getBytes(StandardCharsets.US_ASCII));
			out.flush();
			InputStream in = socket.getInputStream();
			if (line.startsWith("GET")) {
				return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
			}
			byte[] block = new byte[8192];
			int read = in.read(block);
			return new String(block, 0, Math.max(read, 0), StandardCharsets.ISO_8859_1);
		}
	}

	private static UUID section(Cursos cursos, TestOrganization escuela, RestTestClient docente) {
		UUID cohort = cursos.cohorteActiva(escuela, docente).id();
		return Cursos.id(post(docente, "/cohorts/{id}/sections", Map.of("title", "Unidad"), cohort).expectStatus()
				.isCreated());
	}

	private static RestTestClient.ResponseSpec subir(RestTestClient client, UUID section) {
		return client.post().uri(Cursos.BASE + "/sections/{id}/files?name=a.pdf&title=A", section)
				.contentType(MediaType.APPLICATION_OCTET_STREAM).body(PDF).exchange();
	}

	private static long enDisco() {
		try (var paths = Files.walk(SwitchableFiles.DIR)) {
			return paths.filter(Files::isRegularFile).count();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
