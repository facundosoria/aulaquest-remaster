package com.aulaquest.courses;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;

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
