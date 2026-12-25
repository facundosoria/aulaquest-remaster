package com.aulaquest.courses;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.infrastructure.files.FileCleanup;
import com.aulaquest.platform.infrastructure.files.SwitchableFiles;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** La limpieza nocturna con la base de verdad y dos organizaciones. */
@IntegrationTest
class LimpiezaDeArchivosIT {

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountService accounts;
	private final OrganizationSettings settings;
	private final JdbcTemplate jdbc;
	private final SwitchableFiles files;
	private final FileCleanup cleanup;
	private AutoCloseable enabled;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	LimpiezaDeArchivosIT(RestTestClient http, TestOrganizations organizations, AccountService accounts,
			OrganizationSettings settings, JdbcTemplate jdbc, SwitchableFiles files, FileCleanup cleanup) {
		this.http = http;
		this.organizations = organizations;
		this.accounts = accounts;
		this.settings = settings;
		this.jdbc = jdbc;
		this.files = files;
		this.cleanup = cleanup;
	}

	/** La limpieza mira toda la instalación: se saca lo que dejaron otros tests, filas sin archivo incluidas. */
	@BeforeEach
	void prender() throws IOException {
		jdbc.update("DELETE FROM courses_content WHERE kind = 'FILE'");
		jdbc.update("DELETE FROM courses_deleted_file");
		enabled = files.on();
		try (var walk = Files.walk(SwitchableFiles.DIR)) {
			walk.filter(Files::isRegularFile).forEach(LimpiezaDeArchivosIT::delete);
		}
	}

	@AfterEach
	void apagar() throws Exception {
		enabled.close();
	}

	@Test
	void con_dos_organizaciones_borra_solo_lo_borrado_hace_mas_de_siete_dias() {
		Aula una = aula();
		Aula otra = aula();
		Subido usadoUna = subir(una);
		Subido usadoOtra = subir(otra);
		Aula deBaja = aula();
		Subido deUnaCohorteDeBaja = subir(deBaja);
		Subido borradoUna = subir(una);
		Subido borradoOtra = subir(otra);
		// Subidos hace 60 días: lo que cuenta es cuándo se borraron.
		for (Subido subido : new Subido[] { usadoUna, usadoOtra, borradoUna, borradoOtra, deUnaCohorteDeBaja }) {
			envejecer(subido.disco(), 60);
		}
		borrar(una, borradoUna);
		borrar(otra, borradoOtra);
		// Lo de una cohorte dada de baja no se ve, y sigue siendo suyo.
		jdbc.update("UPDATE courses_cohort SET active = false WHERE organization_id = ?", deBaja.escuela().id());
		// Una suspendida sigue teniendo sus archivos.
		jdbc.update("UPDATE identity_organization SET status = 'SUSPENDED' WHERE id = ?", otra.escuela().id());

		assertThat(cleanup.run(Instant.now().plus(Duration.ofDays(6)))).isZero();
		assertThat(borradoUna.disco()).exists();

		assertThat(cleanup.run(Instant.now().plus(Duration.ofDays(8)))).isEqualTo(2);

		assertThat(borradoUna.disco()).doesNotExist();
		assertThat(borradoOtra.disco()).doesNotExist();
		assertThat(usadoUna.disco()).exists();
		assertThat(usadoOtra.disco()).exists();
		assertThat(deUnaCohorteDeBaja.disco()).exists();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM courses_deleted_file", Integer.class)).isZero();
	}

	@Test
	void dar_de_baja_una_cohorte_anota_sus_archivos_y_la_limpieza_los_saca() {
		Aula sigue = aula();
		Subido usado = subir(sigue);
		Aula aula = aula();
		Subido deLaCohorte = subir(aula);
		envejecer(deLaCohorte.disco(), 60);
		UUID cohort = jdbc.queryForObject("SELECT cohort_id FROM courses_section WHERE id = ?", UUID.class,
				aula.section());

		aula.docente().delete().uri(Cursos.BASE + "/cohorts/{id}", cohort).exchange().expectStatus().isNoContent();

		assertThat(jdbc.queryForObject("SELECT count(*) FROM courses_deleted_file WHERE cohort_id = ?", Integer.class,
				cohort)).isEqualTo(1);
		assertThat(cleanup.run(Instant.now().plus(Duration.ofDays(6)))).isZero();
		assertThat(cleanup.run(Instant.now().plus(Duration.ofDays(8)))).isEqualTo(1);
		assertThat(deLaCohorte.disco()).doesNotExist();
		assertThat(usado.disco()).exists();
	}

	@Test
	void dar_de_baja_una_cohorte_no_toca_sus_enlaces() {
		Aula aula = aula();
		subir(aula);
		UUID enlace = Cursos.id(post(aula.docente(), "/sections/{id}/links",
				Map.of("title", "Apunte", "url", "https://ejemplo.test/apunte"), aula.section()).expectStatus()
				.isCreated());
		UUID cohort = jdbc.queryForObject("SELECT cohort_id FROM courses_section WHERE id = ?", UUID.class,
				aula.section());

		aula.docente().delete().uri(Cursos.BASE + "/cohorts/{id}", cohort).exchange().expectStatus().isNoContent();

		assertThat(jdbc.queryForList("SELECT id FROM courses_content WHERE cohort_id = ?", UUID.class, cohort))
				.containsExactly(enlace);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM courses_deleted_file WHERE cohort_id = ?", Integer.class,
				cohort)).isEqualTo(1);
	}

	/** Lo que entra mientras se la da de baja también se anota: la baja espera la cohorte antes de mirar qué tiene. */
	@Test
	void un_archivo_que_entra_mientras_se_da_de_baja_la_cohorte_tambien_se_anota() throws Exception {
		Aula aula = aula();
		UUID cohort = jdbc.queryForObject("SELECT cohort_id FROM courses_section WHERE id = ?", UUID.class,
				aula.section());
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch waiting = new CountDownLatch(1);
		try (var threads = Executors.newFixedThreadPool(2)) {
			Future<?> subida = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForObject("SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE", UUID.class, cohort);
				taken.countDown();
				esperar(waiting);
				jdbc.update(FILA, aula.section());
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			Future<?> baja = threads.submit(() -> aula.docente().delete().uri(Cursos.BASE + "/cohorts/{id}", cohort)
					.exchange().expectStatus().isNoContent());
			// Fuera de la transacción que la tiene: adentro, pg_stat_activity no se vuelve a leer.
			esperarLaBaja();
			waiting.countDown();
			subida.get(20, TimeUnit.SECONDS);
			baja.get(20, TimeUnit.SECONDS);
		}

		assertThat(jdbc.queryForObject("SELECT count(*) FROM courses_deleted_file WHERE cohort_id = ?", Integer.class,
				cohort)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM courses_content WHERE cohort_id = ?", Integer.class,
				cohort)).isZero();
	}

	private static void esperar(CountDownLatch latch) {
		try {
			assertThat(latch.await(20, TimeUnit.SECONDS)).isTrue();
		}
		catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	private void esperarLaBaja() {
		for (int i = 0; i < 400; i++) {
			if (jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
					+ " and wait_event_type = 'Lock' and query ilike '%courses_cohort%'", Integer.class) > 0) {
				return;
			}
			try {
				Thread.sleep(25);
			}
			catch (InterruptedException e) {
				throw new IllegalStateException(e);
			}
		}
		throw new IllegalStateException("La baja no llegó a esperar la cohorte.");
	}

	private static final String FILA = """
			INSERT INTO courses_content (id, version, organization_id, cohort_id, section_id, kind, title, position,
			    file_id, file_name, media_type, size_bytes, sha256, created_at, created_by, updated_at, updated_by)
			SELECT gen_random_uuid(), 0, organization_id, cohort_id, id, 'FILE', 'Entra', 0, gen_random_uuid(),
			    'entra.pdf', 'application/pdf', 1, repeat('0', 64), now(), id, now(), id
			FROM courses_section WHERE id = ?""";

	/**
	 * Si lo que falla no es un rechazo propio, la fila pudo haber quedado: el archivo no se borra en el momento, y si no
	 * quedó lo saca la limpieza como a cualquier archivo sin dueño.
	 */
	@Test
	void si_la_base_falla_al_guardar_la_fila_el_archivo_queda_hasta_la_limpieza() {
		Aula aula = aula();
		Subido usado = subir(aula);
		List<Path> antes = enDisco();
		jdbc.execute("CREATE FUNCTION prueba_corte() RETURNS trigger LANGUAGE plpgsql AS "
				+ "'BEGIN RAISE EXCEPTION ''corte''; END'");
		try {
			jdbc.execute("CREATE TRIGGER prueba_corte BEFORE INSERT ON courses_content FOR EACH ROW "
					+ "WHEN (NEW.title = 'Se corta') EXECUTE FUNCTION prueba_corte()");
			aula.docente().post().uri(Cursos.BASE + "/sections/{id}/files?name=a.pdf&title=Se corta", aula.section())
					.contentType(MediaType.APPLICATION_OCTET_STREAM)
					.body("%PDF-1.7".getBytes(StandardCharsets.US_ASCII)).exchange().expectStatus().is5xxServerError();
		}
		finally {
			jdbc.execute("DROP FUNCTION prueba_corte() CASCADE");
		}
		List<Path> suelto = new ArrayList<>(enDisco());
		suelto.removeAll(antes);
		assertThat(suelto).hasSize(1);

		assertThat(cleanup.run(Instant.now().plus(Duration.ofDays(8)))).isEqualTo(1);

		assertThat(suelto.getFirst()).doesNotExist();
		assertThat(usado.disco()).exists();
	}

	private static List<Path> enDisco() {
		try (var walk = Files.walk(SwitchableFiles.DIR)) {
			return walk.filter(Files::isRegularFile).toList();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private record Aula(TestOrganization escuela, RestTestClient docente, UUID section) {
	}

	private record Subido(UUID content, Path disco) {
	}

	private Aula aula() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos cursos = new Cursos(accounts, settings, http);
		UUID cohort = cursos.cohorteActiva(escuela, docente).id();
		UUID section = Cursos.id(post(docente, "/cohorts/{id}/sections", Map.of("title", "Unidad"), cohort)
				.expectStatus().isCreated());
		return new Aula(escuela, docente, section);
	}

	private Subido subir(Aula aula) {
		UUID content = Cursos.id(aula.docente().post()
				.uri(Cursos.BASE + "/sections/{id}/files?name=a.pdf&title=A", aula.section())
				.contentType(MediaType.APPLICATION_OCTET_STREAM)
				.body("%PDF-1.7".getBytes(StandardCharsets.US_ASCII)).exchange().expectStatus().isCreated());
		String file = jdbc.queryForObject("SELECT file_id::text FROM courses_content WHERE id = ?", String.class,
				content);
		return new Subido(content, SwitchableFiles.DIR.resolve(file.substring(0, 2)).resolve(file));
	}

	private static void borrar(Aula aula, Subido subido) {
		aula.docente().delete().uri(Cursos.BASE + "/contents/{id}", subido.content()).exchange().expectStatus()
				.isNoContent();
	}

	private static void envejecer(Path file, int days) {
		try {
			Files.setLastModifiedTime(file, FileTime.from(Instant.now().minus(Duration.ofDays(days))));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void delete(Path file) {
		try {
			Files.delete(file);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
