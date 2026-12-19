package com.aulaquest.courses;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.courses.Cursos.BASE;
import static com.aulaquest.courses.Cursos.PROBLEM;
import static com.aulaquest.courses.Cursos.body;
import static com.aulaquest.courses.Cursos.crearCohorte;
import static com.aulaquest.courses.Cursos.get;
import static com.aulaquest.courses.Cursos.items;
import static com.aulaquest.courses.Cursos.materia;
import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;

/** Materias: crear, nombres que chocan, activar y desactivar, y quién las ve. Criterios 1 a 3. */
@IntegrationTest
class MateriasIT {

	private static final String MATERIAS = "/course-bases";

	private final TestOrganizations organizations;
	private final Cursos cursos;

	@Autowired
	MateriasIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
	}

	/** Criterio 1. */
	@Test
	void el_docente_crea_una_materia_y_otra_que_se_lee_igual_choca() {
		RestTestClient docente = organizations.create().as(Role.PROFESSOR);

		Map<String, Object> created = body(post(docente, MATERIAS, Map.of("name", " Inglés I ", "shortName", "ING1",
				"shortDescription", "Nivel inicial")).expectStatus().isCreated());
		assertThat(created).containsEntry("name", "Inglés I").containsEntry("shortName", "ING1")
				.containsEntry("shortDescription", "Nivel inicial").containsEntry("active", true);
		assertThat(created.get("longDescription")).isNull();

		post(docente, MATERIAS, Map.of("name", "ingles-i")).expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "name-taken").jsonPath("$.field").isEqualTo("name");
		post(docente, MATERIAS, Map.of("name", "Inglés avanzado", "shortName", " ing1 ")).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.field").isEqualTo("shortName");
		post(docente, MATERIAS, Map.of("name", "Inglés II")).expectStatus().isCreated();
		get(docente, MATERIAS + "/{id}", created.get("id")).expectStatus().isOk().expectBody()
				.jsonPath("$.name").isEqualTo("Inglés I");
	}

	@Test
	void los_textos_se_revisan_y_lo_que_no_existe_es_404() {
		RestTestClient docente = organizations.create().as(Role.PROFESSOR);

		for (Map<String, Object> invalid : List.<Map<String, Object>>of(Map.of(), Map.of("name", "   "),
				Map.of("name", "---"), Map.of("name", "x".repeat(201)), Map.of("name", "Bien", "shortName", "x".repeat(51)),
				Map.of("name", "Bien", "shortDescription", "x".repeat(256)),
				Map.of("name", "Bien", "longDescription", "x".repeat(4001)))) {
			post(docente, MATERIAS, invalid).expectStatus().isBadRequest()
					.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "validation-error");
		}
		post(docente, MATERIAS, Map.of("name", "x".repeat(200), "longDescription", "x".repeat(4000)))
				.expectStatus().isCreated();
		get(docente, MATERIAS + "/{id}", UUID.randomUUID()).expectStatus().isNotFound();
		get(docente, MATERIAS + "/no-es-un-id").expectStatus().isBadRequest();
	}

	@Test
	void editar_listar_y_filtrar_por_activas() {
		RestTestClient docente = organizations.create().as(Role.PROFESSOR);
		UUID algebra = materia(docente, "Álgebra");
		UUID analisis = materia(docente, "Análisis");

		docente.put().uri(BASE + MATERIAS + "/{id}", algebra).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("name", "Álgebra I", "shortName", "ALG")).exchange().expectStatus().isOk()
				.expectBody().jsonPath("$.name").isEqualTo("Álgebra I").jsonPath("$.shortName").isEqualTo("ALG");
		docente.put().uri(BASE + MATERIAS + "/{id}", algebra).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("name", "analisis")).exchange().expectStatus().isEqualTo(409);
		post(docente, MATERIAS + "/{id}/deactivate", Map.of(), analisis).expectStatus().isOk()
				.expectBody().jsonPath("$.active").isEqualTo(false);

		assertThat(items(get(docente, MATERIAS).expectStatus().isOk())).extracting(m -> m.get("name"))
				.containsExactly("Álgebra I", "Análisis");
		assertThat(items(get(docente, MATERIAS + "?active=true").expectStatus().isOk())).extracting(m -> m.get("name"))
				.containsExactly("Álgebra I");
		assertThat(items(get(docente, MATERIAS + "?active=false").expectStatus().isOk())).extracting(m -> m.get("name"))
				.containsExactly("Análisis");
		get(docente, MATERIAS + "?size=101").expectStatus().isBadRequest();
	}

	/** El nombre es único entre las activas: una desactivada lo deja libre, y al volver choca. */
	@Test
	void una_materia_desactivada_libera_su_nombre_y_al_volver_choca() {
		RestTestClient docente = organizations.create().as(Role.PROFESSOR);
		UUID vieja = materia(docente, "Programación");
		post(docente, MATERIAS + "/{id}/deactivate", Map.of(), vieja).expectStatus().isOk();

		materia(docente, "PROGRAMACION");

		post(docente, MATERIAS + "/{id}/activate", Map.of(), vieja).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "name-taken");
		get(docente, MATERIAS + "/{id}", vieja).expectStatus().isOk().expectBody().jsonPath("$.active").isEqualTo(false);
	}

	/** Criterio 2. */
	@Test
	void con_una_cohorte_activa_no_se_desactiva_y_desactivada_no_recibe_cohortes() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID quimica = materia(docente, "Química");
		UUID cohort = cursos.cohorte(escuela, docente, quimica);
		// Una en borrador no la frena; una activa sí.
		post(docente, MATERIAS + "/{id}/activate", Map.of(), quimica).expectStatus().isOk();
		post(docente, "/cohorts/{id}/activate", Map.of(), cohort).expectStatus().isOk();

		post(docente, MATERIAS + "/{id}/deactivate", Map.of(), quimica).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "conflict");

		UUID fisica = materia(docente, "Física");
		cursos.cohorte(escuela, docente, fisica);
		post(docente, MATERIAS + "/{id}/deactivate", Map.of(), fisica).expectStatus().isOk();
		crearCohorte(docente, cursos.nuevaCohorte(escuela, fisica)).expectStatus().isNotFound();
		crearCohorte(docente, cursos.nuevaCohorte(escuela, UUID.randomUUID())).expectStatus().isNotFound();
	}

	/** Criterio 3. */
	@Test
	void el_alumno_no_ve_ni_crea_materias() {
		TestOrganization escuela = organizations.create();
		UUID materia = materia(escuela.as(Role.PROFESSOR), "Lengua");
		RestTestClient alumno = escuela.as(Role.STUDENT);

		get(alumno, MATERIAS).expectStatus().isForbidden().expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "forbidden");
		get(alumno, MATERIAS + "/{id}", materia).expectStatus().isForbidden();
		post(alumno, MATERIAS, Map.of("name", "Mía")).expectStatus().isForbidden();
		crearCohorte(alumno, cursos.nuevaCohorte(escuela, materia)).expectStatus().isForbidden();
		for (Role role : List.of(Role.ADMIN, Role.GESTOR)) {
			get(escuela.as(role), MATERIAS).expectStatus().isOk();
		}
	}
}
