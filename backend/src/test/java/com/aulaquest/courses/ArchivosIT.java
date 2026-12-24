package com.aulaquest.courses;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.infrastructure.files.SwitchableFiles;
import com.aulaquest.platform.spi.files.FileTransfers;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.courses.Cursos.PROBLEM;
import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Subir archivos al material, el cupo de la cohorte y qué queda anotado al borrar. */
@IntegrationTest
class ArchivosIT {

	private static final int MB = 1024 * 1024;
	private static final long QUOTA = 500L * MB;
	private static final byte[] PDF = pdf(1000);

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final OrganizationSettings settings;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final SwitchableFiles files;
	private final FileTransfers transfers;
	private AutoCloseable enabled;

	@Autowired
	ArchivosIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, JdbcTemplate jdbc, TransactionTemplate transaction, SwitchableFiles files,
			FileTransfers transfers) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.settings = settings;
		this.jdbc = jdbc;
		this.transaction = transaction;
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
	void lo_que_sube_el_docente_lo_baja_identico_quien_cursa_con_su_nombre() {
		Aula aula = aula();
		String nombre = "Guía de \"Álgebra\" (2º).pdf";

		UUID archivo = Cursos.id(subir(aula.docente(), aula.section(), nombre, "Guía", PDF).expectStatus()
				.isCreated());

		RestTestClient alumno = inscripto(aula);
		jdbc.update("UPDATE courses_section SET visible = true WHERE id = ?", aula.section());
		var baja = get(alumno, "/contents/{id}/file", archivo).expectStatus().isOk().expectBody(byte[].class)
				.returnResult();
		assertThat(baja.getResponseBody()).isEqualTo(PDF);
		assertThat(baja.getResponseHeaders().getContentDisposition().getFilename()).isEqualTo(nombre);
		get(alumno, "/sections/{id}", aula.section()).expectStatus().isOk().expectBody()
				.jsonPath("$.contents[0].fileName").isEqualTo(nombre).jsonPath("$.contents[0].mediaType")
				.isEqualTo("application/pdf").jsonPath("$.contents[0].size").isEqualTo(PDF.length);
		get(aula.docente(), "/cohorts/{id}/storage", aula.cohort()).expectStatus().isOk().expectBody()
				.jsonPath("$.usedBytes").isEqualTo(PDF.length).jsonPath("$.maxBytes").isEqualTo((int) QUOTA);
		get(alumno, "/cohorts/{id}/storage", aula.cohort()).expectStatus().isForbidden();
	}

	@Test
	void lo_que_no_es_lo_que_dice_o_trae_mal_el_nombre_es_400_y_no_deja_nada() {
		Aula aula = aula();
		long antes = enDisco();

		rechazado(aula, "apunte.pdf", texto("<!DOCTYPE html><script>alert(1)</script>"), "file-type-not-allowed");
		rechazado(aula, "foto.png", texto("<svg xmlns='http://www.w3.org/2000/svg'/>"), "file-type-not-allowed");
		rechazado(aula, "guia.docx", zip("cualquiera.txt"), "file-type-not-allowed");
		rechazado(aula, "notas.txt", new byte[] { 'a', 0, 'b' }, "file-type-not-allowed");
		rechazado(aula, "pagina.html", PDF, "file-type-not-allowed");
		for (String nombre : List.of("../fuera.pdf", "a/b.pdf", "a\\b.pdf", "salto\r\nX: y.pdf", "gpj\u202Efdp.pdf",
				"  ", "x".repeat(252) + ".pdf")) {
			rechazado(aula, nombre, PDF, "validation-error");
		}
		subir(aula.docente(), aula.section(), "a.pdf", "t".repeat(201), PDF).expectStatus().isBadRequest();
		rechazado(aula, "vacio.pdf", new byte[0], "validation-error");

		assertThat(enDisco()).isEqualTo(antes);
		assertThat(filas(aula)).isZero();
		subir(aula.docente(), aula.section(), "x".repeat(251) + ".pdf", "t".repeat(200), PDF).expectStatus()
				.isCreated();
	}

	@Test
	void hasta_20_mb_justos_y_un_byte_mas_es_413_con_o_sin_largo_anunciado() {
		Aula aula = aula();
		long antes = enDisco();

		subir(aula.docente(), aula.section(), "grande.pdf", "Grande", pdf(20 * MB + 1)).expectStatus()
				.isEqualTo(413);
		pedido(aula.docente(), aula.section(), "grande.pdf", "Grande")
				.body(new InputStreamResource(new ByteArrayInputStream(pdf(20 * MB + 1)))).exchange().expectStatus()
				.isEqualTo(413);
		assertThat(enDisco()).isEqualTo(antes);

		subir(aula.docente(), aula.section(), "grande.pdf", "Grande", pdf(20 * MB)).expectStatus().isCreated();
	}

	@Test
	void el_cupo_es_de_la_cohorte_y_lo_borrado_lo_libera() {
		Aula aula = aula();
		ocupar(aula, QUOTA - 5 * MB);
		long antes = enDisco();

		lleno(subir(aula.docente(), aula.section(), "diez.pdf", "Diez", pdf(10 * MB)));
		// Sin anunciar el largo se entera recién al final: igual no queda nada.
		lleno(pedido(aula.docente(), aula.section(), "diez.pdf", "Diez")
				.body(new InputStreamResource(new ByteArrayInputStream(pdf(10 * MB)))).exchange());
		assertThat(enDisco()).isEqualTo(antes);

		UUID justo = Cursos.id(subir(aula.docente(), aula.section(), "cinco.pdf", "Cinco", pdf(5 * MB))
				.expectStatus().isCreated());
		lleno(subir(aula.docente(), aula.section(), "a.pdf", "A", PDF));
		borrar(aula.docente(), "/contents/{id}", justo);
		subir(aula.docente(), aula.section(), "a.pdf", "A", PDF).expectStatus().isCreated();

		// Otra cohorte de la misma escuela tiene su propio cupo.
		var otra = cursos().cohorteActiva(aula.escuela(), aula.docente());
		UUID section = Cursos.id(post(aula.docente(), "/cohorts/{id}/sections", Map.of("title", "Otra"), otra.id())
				.expectStatus().isCreated());
		ocupar(aula, 5 * MB - PDF.length);
		lleno(subir(aula.docente(), aula.section(), "b.pdf", "B", PDF));
		subir(aula.docente(), section, "b.pdf", "B", PDF).expectStatus().isCreated();
	}

	@Test
	void el_cupo_se_vuelve_a_mirar_con_la_cohorte_tomada() throws Exception {
		Aula aula = aula();
		ocupar(aula, QUOTA - PDF.length);
		long antes = enDisco();
		Callable<Integer> subida = () -> subir(aula.docente(), aula.section(), "a.pdf", "A", PDF)
				.returnResult(String.class).getStatus().value();

		// Las dos pasan el control sin bloquear, porque entra una; con la cohorte tomada entra solo una.
		assertThat(mientrasSeTiene(aula.cohort(), subida, subida)).containsExactlyInAnyOrder(201, 409);

		assertThat(usado(aula)).isEqualTo(QUOTA);
		assertThat(enDisco()).isEqualTo(antes + 1);
	}

	@Test
	void borrar_un_contenido_o_su_seccion_anota_cuando_y_deja_el_archivo() {
		Aula aula = aula();
		RestTestClient docente = aula.docente();
		UUID uno = Cursos.id(subir(docente, aula.section(), "uno.pdf", "Uno", PDF).expectStatus().isCreated());
		subir(docente, aula.section(), "dos.pdf", "Dos", PDF).expectStatus().isCreated();
		subir(docente, aula.section(), "tres.pdf", "Tres", PDF).expectStatus().isCreated();
		post(docente, "/sections/{id}/links", Map.of("title", "Enlace", "url", "https://ejemplo.test"),
				aula.section()).expectStatus().isCreated();
		long enDisco = enDisco();

		borrar(docente, "/contents/{id}", uno);
		get(docente, "/contents/{id}/file", uno).expectStatus().isNotFound();
		assertThat(anotados(aula)).isEqualTo(1);

		borrar(docente, "/sections/{id}", aula.section());
		assertThat(anotados(aula)).isEqualTo(3);
		assertThat(usado(aula)).isZero();
		// Del disco los saca la limpieza, 7 días después.
		assertThat(enDisco()).isEqualTo(enDisco);
	}

	@Test
	void solo_sube_quien_escribe_con_la_cohorte_sin_archivar_y_con_lugar() throws Exception {
		Aula aula = aula();
		Cursos.Cuenta lectura = cursos().cuenta(aula.escuela(), Role.PROFESSOR, "Lectura");
		post(aula.docente(), "/cohorts/{id}/professors",
				Map.of("accountId", lectura.id(), "role", "PROFESSOR_READ_ONLY"), aula.cohort())
				.expectStatus().isCreated();
		long antes = enDisco();

		for (RestTestClient fuera : List.of(lectura.client(), inscripto(aula))) {
			subir(fuera, aula.section(), "a.pdf", "A", PDF).expectStatus().isForbidden();
		}
		subir(http, aula.section(), "a.pdf", "A", PDF).expectStatus().isUnauthorized();
		subir(organizations.create().as(Role.ADMIN), aula.section(), "a.pdf", "A", PDF).expectStatus().isNotFound();

		UUID docente = jdbc.queryForObject("SELECT created_by FROM courses_section WHERE id = ?", UUID.class,
				aula.section());
		try (var una = transfers.upload(docente); var otra = transfers.upload(UUID.randomUUID());
				var tercera = transfers.upload(UUID.randomUUID()); var cuarta = transfers.upload(UUID.randomUUID())) {
			subir(aula.docente(), aula.section(), "a.pdf", "A", PDF).expectStatus().isEqualTo(503).expectBody()
					.jsonPath("$.type").isEqualTo(PROBLEM + "files-busy");
		}

		enabled.close();
		subir(aula.docente(), aula.section(), "a.pdf", "A", PDF).expectStatus().isEqualTo(503).expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "files-unavailable");
		enabled = files.on();

		jdbc.update("UPDATE courses_cohort SET status = 'ARCHIVED' WHERE id = ?", aula.cohort());
		subir(aula.docente(), aula.section(), "a.pdf", "A", PDF).expectStatus().isEqualTo(409);
		assertThat(enDisco()).isEqualTo(antes);
	}

	private void rechazado(Aula aula, String name, byte[] bytes, String problem) {
		subir(aula.docente(), aula.section(), name, "Título", bytes).expectStatus().isBadRequest().expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + problem);
	}

	private static void lleno(RestTestClient.ResponseSpec response) {
		response.expectStatus().isEqualTo(409).expectBody().jsonPath("$.type")
				.isEqualTo(PROBLEM + "storage-quota-exceeded");
	}

	private static RestTestClient.RequestBodySpec pedido(RestTestClient client, UUID section, String name,
			String title) {
		return client.post().uri(Cursos.BASE + "/sections/{id}/files?name={name}&title={title}", section, name, title)
				.contentType(MediaType.APPLICATION_OCTET_STREAM);
	}

	private static RestTestClient.ResponseSpec subir(RestTestClient client, UUID section, String name, String title,
			byte[] bytes) {
		return pedido(client, section, name, title).body(bytes).exchange();
	}

	private static void borrar(RestTestClient client, String path, UUID id) {
		client.delete().uri(Cursos.BASE + path, id).exchange().expectStatus().isNoContent();
	}

	private static byte[] pdf(int size) {
		byte[] bytes = new byte[size];
		Arrays.fill(bytes, (byte) 'a');
		System.arraycopy("%PDF-".getBytes(StandardCharsets.US_ASCII), 0, bytes, 0, 5);
		return bytes;
	}

	private static byte[] texto(String text) {
		return text.getBytes(StandardCharsets.UTF_8);
	}

	private static byte[] zip(String entry) {
		var bytes = new ByteArrayOutputStream();
		try (var zip = new ZipOutputStream(bytes)) {
			zip.putNextEntry(new ZipEntry(entry));
			zip.write('a');
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return bytes.toByteArray();
	}

	private static long enDisco() {
		try (var paths = Files.walk(SwitchableFiles.DIR)) {
			return paths.filter(Files::isRegularFile).count();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private int filas(Aula aula) {
		return jdbc.queryForObject("SELECT count(*) FROM courses_content WHERE cohort_id = ?", Integer.class,
				aula.cohort());
	}

	private int anotados(Aula aula) {
		return jdbc.queryForObject("SELECT count(*) FROM courses_deleted_file WHERE cohort_id = ?"
				+ " AND deleted_at > now() - interval '1 minute'", Integer.class, aula.cohort());
	}

	private long usado(Aula aula) {
		return jdbc.queryForObject("SELECT coalesce(sum(size_bytes), 0) FROM courses_content WHERE cohort_id = ?",
				Long.class, aula.cohort());
	}

	/** Filas de archivos que no están en el disco: para el cupo alcanza con lo que dicen. */
	private void ocupar(Aula aula, long bytes) {
		jdbc.update(OCUPAR, bytes, aula.section());
	}

	private static final String OCUPAR = """
			INSERT INTO courses_content (id, version, organization_id, cohort_id, section_id, kind, title, position,
			    file_id, file_name, media_type, size_bytes, sha256, created_at, created_by, updated_at, updated_by)
			SELECT gen_random_uuid(), 0, organization_id, cohort_id, id, 'FILE', 'Ocupa', 0, gen_random_uuid(),
			    'ocupa.pdf', 'application/pdf', ?, repeat('0', 64), now(), id, now(), id
			FROM courses_section WHERE id = ?""";

	/** Manda los pedidos con la cohorte tomada, y la suelta cuando todos están esperándola. */
	@SafeVarargs
	private List<Integer> mientrasSeTiene(UUID cohort, Callable<Integer>... pedidos) throws Exception {
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService threads = Executors.newFixedThreadPool(pedidos.length + 1);
		try {
			Future<?> holder = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForObject("SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE", UUID.class, cohort);
				taken.countDown();
				try {
					release.await(20, TimeUnit.SECONDS);
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			List<Future<Integer>> responses = new ArrayList<>();
			for (var pedido : pedidos) {
				responses.add(threads.submit(pedido));
			}
			for (int i = 0; i < 200 && waiting() < pedidos.length; i++) {
				Thread.sleep(25);
			}
			assertThat(waiting()).as("pedidos esperando la cohorte").isEqualTo(pedidos.length);
			release.countDown();
			holder.get(20, TimeUnit.SECONDS);
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> response : responses) {
				statuses.add(response.get(20, TimeUnit.SECONDS));
			}
			return statuses;
		}
		finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	private int waiting() {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike '%courses_cohort%'", Integer.class);
	}

	private record Aula(TestOrganization escuela, RestTestClient docente, Cursos.Activa activa, UUID section) {
		UUID cohort() {
			return activa.id();
		}
	}

	private Aula aula() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa activa = cursos().cohorteActiva(escuela, docente);
		UUID section = Cursos.id(post(docente, "/cohorts/{id}/sections", Map.of("title", "Unidad"), activa.id())
				.expectStatus().isCreated());
		return new Aula(escuela, docente, activa, section);
	}

	private Cursos cursos() {
		return new Cursos(accounts, settings, http);
	}

	private RestTestClient inscripto(Aula aula) {
		Cursos.Cuenta alumno = cursos().cuenta(aula.escuela(), Role.STUDENT, "Alumna");
		String enrollment = (String) body(post(alumno.client(), "/enrollments", Map.of("invitationCode",
				aula.activa().code(), "studentNumber", UUID.randomUUID().toString().substring(0, 8)))
				.expectStatus().isCreated()).get("id");
		post(aula.docente(), "/enrollments/{id}/approve", Map.of("reason", "ok"), enrollment).expectStatus().isOk();
		return alumno.client();
	}
}
