package com.aulaquest.courses;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.infrastructure.files.SwitchableFiles;
import com.aulaquest.platform.spi.files.FileTransfers;
import com.aulaquest.platform.spi.files.StoredFile;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.courses.Cursos.PROBLEM;
import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Bajar un archivo del material. Todavía no se sube: cada test lo deja con {@code FileStore}. */
@IntegrationTest
class BajarArchivoIT {

	private static final String FILE = "/contents/{id}/file";
	private static final byte[] PDF = "%PDF-1.7\napunte".getBytes(StandardCharsets.US_ASCII);
	private static final String NAME = "Álgebra \"final\" ñ.pdf";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final OrganizationSettings settings;
	private final JdbcTemplate jdbc;
	private final SwitchableFiles files;
	private final FileTransfers transfers;
	private AutoCloseable enabled;

	@Autowired
	BajarArchivoIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, JdbcTemplate jdbc, SwitchableFiles files, FileTransfers transfers) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.settings = settings;
		this.jdbc = jdbc;
		this.files = files;
		this.transfers = transfers;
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
	void el_alumno_que_cursa_lo_baja_identico_con_su_nombre_y_como_descarga() {
		Aula aula = aula();
		UUID archivo = archivo(aula);
		Cursos.Cuenta alumno = inscripto(aula, "APPROVED");

		var result = get(alumno.client(), FILE, archivo).expectStatus().isOk().expectBody(byte[].class).returnResult();

		assertThat(result.getResponseBody()).isEqualTo(PDF);
		HttpHeaders headers = result.getResponseHeaders();
		assertThat(headers.getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
		assertThat(headers.getContentLength()).isEqualTo(PDF.length);
		assertThat(headers.getContentDisposition().getType()).isEqualTo("attachment");
		assertThat(headers.getContentDisposition().getFilename()).isEqualTo(NAME);
		assertThat(headers.getFirst(HttpHeaders.CONTENT_DISPOSITION))
				.contains("filename*=UTF-8''%C3%81lgebra%20%22final%22%20%C3%B1.pdf");
		assertThat(headers.getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
		assertThat(headers.getFirst("Content-Security-Policy")).isEqualTo("sandbox; default-src 'none'");
		assertThat(headers.getFirst(HttpHeaders.CACHE_CONTROL)).isEqualTo("private, no-store");

		// Se ve en la sección, y de él solo cambian el título y la descripción.
		get(alumno.client(), "/sections/{id}", section(aula)).expectStatus().isOk().expectBody()
				.jsonPath("$.contents[0].kind").isEqualTo("FILE").jsonPath("$.contents[0].fileName").isEqualTo(NAME)
				.jsonPath("$.contents[0].size").isEqualTo(PDF.length).jsonPath("$.contents[0].url").isEmpty();
		editar(aula, archivo, Map.of("title", "Otro", "version", 0)).expectStatus().isOk();
		editar(aula, archivo, Map.of("title", "Otro", "url", "https://ejemplo.test", "version", 1)).expectStatus()
				.isBadRequest();
	}

	@Test
	void un_texto_se_baja_sin_anunciar_codificacion() {
		Aula aula = aula();
		UUID archivo = archivo(aula);
		jdbc.update("UPDATE courses_content SET media_type = 'text/csv' WHERE id = ?", archivo);

		get(aula.docente(), FILE, archivo).expectStatus().isOk().expectHeader()
				.valueEquals(HttpHeaders.CONTENT_TYPE, "text/csv");
	}

	@Test
	void no_baja_nada_quien_no_cursa_ni_de_una_seccion_oculta() {
		Aula aula = aula();
		UUID archivo = archivo(aula);
		RestTestClient alumno = inscripto(aula, "APPROVED").client();
		Cursos.Cuenta lectura = cursos().cuenta(aula.escuela(), Role.PROFESSOR, "Lectura");
		post(aula.docente(), "/cohorts/{id}/professors",
				Map.of("accountId", lectura.id(), "role", "PROFESSOR_READ_ONLY"), aula.cohort())
				.expectStatus().isCreated();

		for (RestTestClient fuera : List.of(inscripto(aula, "PENDING").client(), inscripto(aula, "WITHDRAWN").client(),
				cursos().cuenta(aula.escuela(), Role.STUDENT, "Ajena").client(),
				cursos().cuenta(aula.escuela(), Role.PROFESSOR, "Sinpapel").client(),
				cursos().cuenta(aula.escuela(), Role.GESTOR, "Gestora").client())) {
			get(fuera, FILE, archivo).expectStatus().isForbidden();
		}
		get(http, FILE, archivo).expectStatus().isUnauthorized();
		get(organizations.create().as(Role.ADMIN), FILE, archivo).expectStatus().isNotFound();
		for (RestTestClient personal : List.of(aula.docente(), lectura.client(), aula.escuela().as(Role.ADMIN))) {
			get(personal, FILE, archivo).expectStatus().isOk();
		}

		jdbc.update("UPDATE courses_section SET visible = false WHERE cohort_id = ?", aula.cohort());
		get(alumno, FILE, archivo).expectStatus().isNotFound();
		get(lectura.client(), FILE, archivo).expectStatus().isOk();

		// Archivada se sigue bajando; un enlace no es un archivo.
		jdbc.update("UPDATE courses_section SET visible = true WHERE cohort_id = ?", aula.cohort());
		UUID enlace = Cursos.id(post(aula.docente(), "/sections/{id}/links",
				Map.of("title", "Enlace", "url", "https://ejemplo.test"), section(aula)).expectStatus().isCreated());
		get(alumno, FILE, enlace).expectStatus().isNotFound();
		jdbc.update("UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?", aula.cohort());
		get(alumno, FILE, archivo).expectStatus().isOk();
	}

	@Test
	void sin_lugar_entre_las_transferencias_es_503_y_el_resto_sigue_andando() {
		Aula aula = aula();
		UUID archivo = archivo(aula);
		Cursos.Cuenta ana = inscripto(aula, "APPROVED");
		// Cada bajada suelta su lugar: más de dos seguidas andan.
		for (int i = 0; i < 4; i++) {
			get(ana.client(), FILE, archivo).expectStatus().isOk();
		}

		List<FileTransfers.Transfer> ocupados = new ArrayList<>();
		try {
			ocupados.add(transfers.download(ana.id()));
			ocupados.add(transfers.download(ana.id()));
			lleno(ana.client(), archivo);
			get(aula.docente(), FILE, archivo).expectStatus().isOk();
			for (int i = 0; i < 8; i++) {
				ocupados.add(transfers.download(UUID.randomUUID()));
			}
			lleno(aula.docente(), archivo);
			get(aula.docente(), "/cohorts/{id}/sections", aula.cohort()).expectStatus().isOk();
		}
		finally {
			ocupados.forEach(FileTransfers.Transfer::close);
		}
		get(ana.client(), FILE, archivo).expectStatus().isOk();
	}

	@Test
	void sin_carpeta_o_sin_el_archivo_en_el_disco_es_503_y_las_secciones_andan() throws Exception {
		Aula aula = aula();
		UUID archivo = archivo(aula);

		enabled.close();
		no_disponible(aula, archivo);
		get(aula.docente(), "/cohorts/{id}/sections", aula.cohort()).expectStatus().isOk();

		enabled = files.on();
		String disco = jdbc.queryForObject("SELECT file_id::text FROM courses_content WHERE id = ?", String.class,
				archivo);
		Files.delete(SwitchableFiles.DIR.resolve(disco.substring(0, 2)).resolve(disco));
		no_disponible(aula, archivo);
	}

	private static void no_disponible(Aula aula, UUID archivo) {
		get(aula.docente(), FILE, archivo).expectStatus().isEqualTo(503).expectBody().jsonPath("$.type")
				.isEqualTo(PROBLEM + "files-unavailable");
	}

	private static void lleno(RestTestClient client, UUID archivo) {
		get(client, FILE, archivo).expectStatus().isEqualTo(503).expectHeader().exists(HttpHeaders.RETRY_AFTER)
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "files-busy");
	}

	private record Aula(TestOrganization escuela, RestTestClient docente, Cursos.Activa activa) {
		UUID cohort() {
			return activa.id();
		}
	}

	private Aula aula() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		return new Aula(escuela, docente, cursos().cohorteActiva(escuela, docente));
	}

	private Cursos cursos() {
		return new Cursos(accounts, settings, http);
	}

	/** Una sección visible con un archivo guardado y su fila. */
	private UUID archivo(Aula aula) {
		UUID section = Cursos.id(post(aula.docente(), "/cohorts/{id}/sections", Map.of("title", "Unidad"),
				aula.cohort()).expectStatus().isCreated());
		jdbc.update("UPDATE courses_section SET visible = true WHERE id = ?", section);
		StoredFile stored = files.store(new ByteArrayInputStream(PDF), PDF.length, path -> { });
		UUID content = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO courses_content (id, version, organization_id, cohort_id, section_id, kind, title, position,
				    file_id, file_name, media_type, size_bytes, sha256, created_at, created_by, updated_at, updated_by)
				SELECT ?, 0, organization_id, cohort_id, id, 'FILE', 'Apunte', 0, ?, ?, 'application/pdf', ?, ?,
				    now(), id, now(), id
				FROM courses_section WHERE id = ?""", content, stored.id(), NAME, stored.size(), stored.sha256(), section);
		return content;
	}

	private UUID section(Aula aula) {
		return jdbc.queryForObject("SELECT id FROM courses_section WHERE cohort_id = ?", UUID.class, aula.cohort());
	}

	private Cursos.Cuenta inscripto(Aula aula, String status) {
		Cursos.Cuenta alumno = cursos().cuenta(aula.escuela(), Role.STUDENT, "Alumna");
		String enrollment = (String) body(post(alumno.client(), "/enrollments", Map.of("invitationCode",
				aula.activa().code(), "studentNumber", UUID.randomUUID().toString().substring(0, 8)))
				.expectStatus().isCreated()).get("id");
		if (!status.equals("PENDING")) {
			post(aula.docente(), "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		}
		if (status.equals("WITHDRAWN")) {
			post(aula.docente(), "/enrollments/{id}/withdraw", Map.of("reason", "se fue"), enrollment).expectStatus()
					.isOk();
		}
		return alumno;
	}

	private static RestTestClient.ResponseSpec editar(Aula aula, UUID content, Map<String, Object> body) {
		return aula.docente().put().uri(Cursos.BASE + "/contents/{id}", content).contentType(MediaType.APPLICATION_JSON)
				.body(body).exchange();
	}
}
