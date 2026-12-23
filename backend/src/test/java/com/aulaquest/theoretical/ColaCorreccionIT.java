package com.aulaquest.theoretical;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.LongStream;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.application.AttemptExpirySweep;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.theoretical.Corregibles.guardar;
import static org.assertj.core.api.Assertions.assertThat;

/** La lista de pendientes ({@code theoretical-correccion}, criterios 5, 11, 13, 14 y 15). */
@IntegrationTest
class ColaCorreccionIT {

	private final TestOrganizations organizations;
	private final AttemptExpirySweep sweep;
	private final EntityManagerFactory entityManagers;
	private final JdbcTemplate jdbc;
	private final Desafios desafios;

	@Autowired
	ColaCorreccionIT(TestOrganizations organizations, AttemptExpirySweep sweep, EntityManagerFactory entityManagers,
			JdbcTemplate jdbc, AccountService accounts, RestTestClient http) {
		this.organizations = organizations;
		this.sweep = sweep;
		this.entityManagers = entityManagers;
		this.jdbc = jdbc;
		this.desafios = new Desafios(accounts, http);
	}

	@Test
	void cada_fila_sale_del_mas_viejo_al_mas_nuevo_se_filtra_y_se_pagina() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID primero = Corregibles.publicado(curso, Map.of("title", "Primero"));
		UUID ultimo = Corregibles.entregado(curso, primero);
		UUID a = Corregibles.enCorreccion(curso, Map.of());
		UUID b = Corregibles.enCorreccion(curso, Map.of());
		UUID c = Corregibles.enCorreccion(curso, Map.of());
		// Tres a la misma hora, con los ids al revés de como entraron: desempata el id. El primero entregado queda último.
		Timestamp hora = Timestamp.from(Instant.now().truncatedTo(ChronoUnit.SECONDS));
		String base = UUID.randomUUID().toString().substring(0, 35);
		int orden = 3;
		for (UUID intento : List.of(a, b, c)) {
			jdbc.update("UPDATE theoretical_grading SET submitted_at = ?, id = ?::uuid WHERE attempt_id = ?", hora,
					base + orden--, intento);
		}
		jdbc.update("UPDATE theoretical_grading SET submitted_at = ? WHERE attempt_id = ?",
				Timestamp.from(hora.toInstant().plusSeconds(60)), ultimo);

		Map<String, Object> todo = lista(curso.docente(), curso, "");

		assertThat(todo).containsEntry("totalItems", 4).containsEntry("size", 20);
		assertThat(intentos(todo)).containsExactly(c, b, a, ultimo);
		assertThat(filas(todo).get(3)).containsEntry("challengeId", primero.toString())
				.containsEntry("challengeTitle", "Primero").containsEntry("studentId", curso.alumnoId().toString())
				.containsEntry("openQuestions", 2).containsEntry("state", "PENDING")
				.containsEntry("submittedAt", hora.toInstant().plusSeconds(60).toString());
		assertThat((String) filas(todo).get(3).get("studentName")).isNotBlank();
		assertThat(intentos(lista(curso.docente(), curso, "?size=3"))).containsExactly(c, b, a);
		Map<String, Object> segunda = lista(curso.docente(), curso, "?size=3&page=1");
		assertThat(intentos(segunda)).containsExactly(ultimo);
		assertThat(segunda).containsEntry("totalItems", 4).containsEntry("page", 1);
		Map<String, Object> filtrada = lista(curso.docente(), curso, "?challengeId=" + primero);
		assertThat(intentos(filtrada)).containsExactly(ultimo);
		assertThat(filtrada).containsEntry("totalItems", 1);
		for (String malo : List.of("?size=0", "?size=101", "?page=-1")) {
			problema(pedir(curso.docente(), curso.cohorte().id(), malo), 400, "validation-error");
		}
	}

	@Test
	void la_guardada_sin_publicar_se_ve_como_tal_y_publicada_sale() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID porDocente = Corregibles.enCorreccion(curso, Map.of());
		UUID porAlumno = Corregibles.enCorreccion(curso, Map.of());
		guardarSinPublicar(curso, porDocente);
		guardarSinPublicar(curso, porAlumno);
		assertThat(filas(lista(curso.docente(), curso, ""))).extracting(f -> f.get("state"))
				.containsExactly("UNPUBLISHED", "UNPUBLISHED");

		guardar(curso.docente(), porDocente, 25, 25).expectStatus().isOk();
		assertThat(intentos(lista(curso.docente(), curso, ""))).containsExactly(porAlumno);
		entregar(curso.alumno(), porAlumno).expectStatus().isOk();
		assertThat(intentos(lista(curso.docente(), curso, ""))).isEmpty();

		// Publicado y sin anotar (se cayó entre las dos cosas): el intento está cerrado y no se muestra.
		assertThat(jdbc.update("UPDATE theoretical_grading SET done_at = NULL WHERE attempt_id = ?", porDocente))
				.isEqualTo(1);
		assertThat(lista(curso.docente(), curso, "")).containsEntry("totalItems", 0);
	}

	@Test
	void el_vencido_aparece_y_al_corregirlo_cierra_por_vencimiento() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Corregibles.publicado(curso, Map.of("timeLimitMinutes", 30));
		UUID intento = id(Desafios.abrir(curso.alumno(), desafio).expectStatus().isCreated());
		Teorico.responder(curso.alumno(), intento, 2, Map.of("text", "Antes")).expectStatus().isOk();
		jdbc.update("UPDATE challenges_attempt SET expires_at = now() - interval '1 minute' WHERE id = ?", intento);

		sweep.closeExpired(Instant.now());

		assertThat(intentos(lista(curso.docente(), curso, ""))).containsExactly(intento);
		guardar(curso.docente(), intento, List.of(Corregibles.puntaje(2, 25, null))).expectStatus().isOk();
		assertThat(jdbc.queryForObject("SELECT closed_by FROM challenges_attempt WHERE id = ?", String.class, intento))
				.isEqualTo("EXPIRY");
		assertThat(intentos(lista(curso.docente(), curso, ""))).isEmpty();
	}

	@Test
	void el_cancelado_no_se_muestra_ni_achica_las_paginas_y_el_retirado_sin_cancelar_sigue() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		Desafios.Curso vuelve = otroAlumno(curso, "Vuelve");
		Desafios.Curso retirado = otroAlumno(curso, "Retirado");
		UUID desafio = Corregibles.publicado(curso, Map.of());
		UUID cancelado = Corregibles.entregado(curso, desafio);
		UUID canceladoYReinscripto = Corregibles.entregado(vuelve, desafio);
		UUID sinCancelar = Corregibles.entregado(retirado, desafio);
		Desafios.retirar(curso.docente(), curso.inscripcion());
		Desafios.retirar(curso.docente(), vuelve.inscripcion());
		Desafios.retirar(curso.docente(), retirado.inscripcion());
		entregar(curso.alumno(), cancelado).expectStatus().isOk();
		entregar(vuelve.alumno(), canceladoYReinscripto).expectStatus().isOk();
		Desafios.validado(curso.docente(), vuelve.alumno(), curso.cohorte(), "L-OTRA-VEZ");

		Map<String, Object> pagina = lista(curso.docente(), curso, "?size=1");

		assertThat(intentos(pagina)).containsExactly(sinCancelar);
		assertThat(pagina).containsEntry("totalItems", 1);
		assertThat(filas(pagina).getFirst()).containsEntry("studentName", null).containsEntry("state", "PENDING");
		assertThat(body(guardar(curso.docente(), sinCancelar, 25, 25).expectStatus().isOk()))
				.containsEntry("outcome", "CANCELLED");
		assertThat(lista(curso.docente(), curso, "")).containsEntry("totalItems", 0);
	}

	@Test
	void la_ven_el_personal_de_la_cohorte_y_el_administrador_y_nadie_mas() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		Corregibles.enCorreccion(curso, Map.of());
		Desafios.Cuenta lector = desafios.cuenta(escuela, Role.PROFESSOR, "Lector");
		Desafios.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");
		Desafios.Cuenta ajeno = desafios.cuenta(escuela, Role.PROFESSOR, "Ajeno");

		for (RestTestClient quien : List.of(curso.docente(), lector.client(), escuela.as(Role.ADMIN))) {
			assertThat(lista(quien, curso, "")).containsEntry("totalItems", 1);
		}
		problema(pedir(ajeno.client(), cohorte, ""), 403, "forbidden");
		problema(pedir(curso.alumno(), cohorte, ""), 403, "forbidden");
		TestOrganization otra = organizations.create();
		problema(pedir(otra.as(Role.PROFESSOR), cohorte, ""), 404, "not-found");
		problema(pedir(otra.as(Role.ADMIN), cohorte, ""), 404, "not-found");
		problema(pedir(curso.docente(), UUID.randomUUID(), ""), 404, "not-found");
		// Otra cohorte de la misma organización no trae las filas de esta, ni filtrando por su desafío.
		Desafios.Cohorte vacia = Desafios.cohorteActiva(curso.docente());
		UUID desafio = jdbc.queryForObject("SELECT challenge_id FROM theoretical_grading WHERE cohort_id = ?",
				UUID.class, cohorte);
		for (String filtro : List.of("", "?challengeId=" + desafio)) {
			assertThat(body(pedir(curso.docente(), vacia.id(), filtro).expectStatus().isOk()))
					.containsEntry("totalItems", 0);
		}
	}

	@Test
	void mas_filas_no_son_mas_consultas() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		Corregibles.enCorreccion(curso, Map.of());
		long conUna = consultas(curso);
		for (int i = 0; i < 3; i++) {
			Corregibles.enCorreccion(curso, Map.of());
		}

		assertThat(consultas(curso)).isEqualTo(conUna);
	}

	/** El mínimo de tres pedidos: una tarea de fondo puede sumar consultas, no restarlas. */
	private long consultas(Desafios.Curso curso) {
		Statistics statistics = entityManagers.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		try {
			return LongStream.range(0, 3).map(i -> {
				long antes = statistics.getPrepareStatementCount();
				lista(curso.docente(), curso, "");
				return statistics.getPrepareStatementCount() - antes;
			}).min().orElseThrow();
		} finally {
			statistics.setStatisticsEnabled(false);
		}
	}

	/** El mismo curso visto por otro alumno validado. */
	private Desafios.Curso otroAlumno(Desafios.Curso curso, String apellido) {
		Desafios.Cuenta cuenta = desafios.cuenta(curso.escuela(), Role.STUDENT, apellido);
		UUID inscripcion = Desafios.validado(curso.docente(), cuenta.client(), curso.cohorte(), "L-" + apellido);
		return new Desafios.Curso(curso.escuela(), curso.docente(), curso.cohorte(), cuenta.client(), cuenta.id(),
				inscripcion);
	}

	/** La publicación falla por una restricción puesta solo para este intento: como una caída entre las dos. */
	private void guardarSinPublicar(Desafios.Curso curso, UUID intento) {
		jdbc.execute("ALTER TABLE challenges_attempt ADD CONSTRAINT falla_al_listar CHECK (id <> '" + intento
				+ "' OR status = 'OPEN') NOT VALID");
		try {
			assertThat(guardar(curso.docente(), intento, 25, 25).returnResult().getStatus().isError()).isTrue();
		} finally {
			jdbc.execute("ALTER TABLE challenges_attempt DROP CONSTRAINT falla_al_listar");
		}
	}

	private static RestTestClient.ResponseSpec pedir(RestTestClient quien, UUID cohorte, String filtro) {
		return get(quien, Teorico.BASE + "/cohorts/" + cohorte + "/gradings" + filtro);
	}

	private static Map<String, Object> lista(RestTestClient quien, Desafios.Curso curso, String filtro) {
		return body(pedir(quien, curso.cohorte().id(), filtro).expectStatus().isOk());
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> filas(Map<String, Object> pagina) {
		return (List<Map<String, Object>>) pagina.get("items");
	}

	private static List<UUID> intentos(Map<String, Object> pagina) {
		return filas(pagina).stream().map(f -> UUID.fromString((String) f.get("attemptId"))).toList();
	}
}
