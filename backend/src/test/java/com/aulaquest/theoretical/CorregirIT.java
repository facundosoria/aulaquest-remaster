package com.aulaquest.theoretical;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.theoretical.Corregibles.foto;
import static com.aulaquest.theoretical.Corregibles.guardar;
import static com.aulaquest.theoretical.Corregibles.puntaje;
import static org.assertj.core.api.Assertions.assertThat;

/** El docente corrige ({@code theoretical-correccion}, criterios 7 a 9, 14 y 15). */
@IntegrationTest
class CorregirIT {

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final DesafiosIT.Oyente oyente;
	private final JdbcTemplate jdbc;

	@Autowired
	CorregirIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, DesafiosIT.Oyente oyente,
			JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.oyente = oyente;
		this.jdbc = jdbc;
	}

	@Test
	void guardar_publica_la_nota_una_vez_y_repetirlo_no_mueve_nada() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID intento = Corregibles.enCorreccion(curso, jdbc, Map.of());
		Desafios.Cuenta gestor = desafios.cuenta(escuela, Role.GESTOR, "Gestora");
		Desafios.asignar(curso.docente(), curso.cohorte(), gestor.id(), "GESTOR");
		List<Map<String, Object>> puntajes = List.of(puntaje(2, 25, "  Muy bien  "), puntaje(3, 12.5, null));

		assertThat(body(guardar(curso.docente(), intento, puntajes).expectStatus().isOk()))
				.containsEntry("attemptId", intento.toString()).containsEntry("outcome", "GRADED");

		assertThat(jdbc.queryForMap("SELECT status, score::text AS score, coins_awarded, xp_awarded FROM challenges_attempt"
				+ " WHERE id = ?", intento)).containsEntry("status", "GRADED").containsEntry("score", "87.50")
				.containsEntry("coins_awarded", 50).satisfies(a -> assertThat((Integer) a.get("xp_awarded")).isPositive());
		assertThat(jdbc.queryForList("SELECT feedback FROM theoretical_attempt_question WHERE attempt_id = ?"
				+ " ORDER BY position", String.class, intento)).containsExactly(null, "Muy bien", null);
		assertThat(jdbc.queryForObject("SELECT done_at IS NOT NULL AND graded_by IS NOT NULL FROM theoretical_grading"
				+ " WHERE attempt_id = ?", Boolean.class, intento)).isTrue();
		assertThat(oyente.corregidos(intento)).hasSize(1);
		String foto = foto(jdbc, intento);

		for (RestTestClient quien : List.of(curso.docente(), gestor.client())) {
			assertThat(body(guardar(quien, intento, List.of(puntaje(3, 12.50, " "), puntaje(2, 25.00, "Muy bien")))
					.expectStatus().isOk())).containsEntry("outcome", "GRADED");
		}
		problema(guardar(gestor.client(), intento, List.of(puntaje(2, 25, "Muy bien"), puntaje(3, 12.51, null))), 409,
				"conflict");
		problema(guardar(curso.docente(), intento, List.of(puntaje(2, 25, "Otra"), puntaje(3, 12.5, null))), 409,
				"conflict");

		assertThat(foto(jdbc, intento)).isEqualTo(foto);
		assertThat(oyente.corregidos(intento)).hasSize(1);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	@Test
	void lo_que_no_cumple_las_reglas_es_400_y_no_cambia_nada() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = Corregibles.enCorreccion(curso, jdbc, Map.of());
		String foto = foto(jdbc, intento);
		Map<String, Object> tres = puntaje(3, 1, null);
		for (List<Map<String, Object>> malo : List.of(List.of(puntaje(2, -0.01, null), tres),
				List.of(puntaje(2, 25.01, null), tres), List.of(puntaje(2, 1.001, null), tres),
				List.of(puntaje(2, 1, "a".repeat(2_001)), tres), List.of(puntaje(1, 1, null), puntaje(2, 1, null), tres),
				List.of(puntaje(2, 1, null), puntaje(2, 1, null), tres), List.of(tres),
				List.of(puntaje(2.5, 1, null), tres), List.of(puntaje(2, 1, "nulo \u0000"), tres))) {
			problema(guardar(curso.docente(), intento, malo), 400, "validation-error");
		}
		assertThat(foto(jdbc, intento)).isEqualTo(foto);

		guardar(curso.docente(), intento, List.of(puntaje(2, 0, "한".repeat(2_000)), puntaje(3, 25, null)))
				.expectStatus().isOk();
	}

	@Test
	void sin_papel_de_escritura_es_403_y_de_otra_organizacion_404() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID intento = Corregibles.enCorreccion(curso, jdbc, Map.of());
		Desafios.Cuenta lector = desafios.cuenta(escuela, Role.PROFESSOR, "Lector");
		Desafios.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");
		Desafios.Cuenta ajeno = desafios.cuenta(escuela, Role.PROFESSOR, "Ajeno");
		Desafios.cohorteActiva(ajeno.client());
		String foto = foto(jdbc, intento);

		for (RestTestClient quien : List.of(lector.client(), escuela.as(Role.ADMIN), curso.alumno(), ajeno.client())) {
			problema(guardar(quien, intento, 1, 1), 403, "forbidden");
			problema(guardar(quien, intento, 99, 99), 403, "forbidden");
		}
		// El alumno y el administrador no se enteran de si el intento existe: no tienen el permiso.
		for (RestTestClient quien : List.of(escuela.as(Role.ADMIN), curso.alumno())) {
			problema(guardar(quien, UUID.randomUUID(), 1, 1), 403, "forbidden");
		}
		TestOrganization otra = organizations.create();
		problema(guardar(otra.as(Role.PROFESSOR), intento, 1, 1), 404, "not-found");
		problema(guardar(curso.docente(), UUID.randomUUID(), 1, 1), 404, "not-found");
		assertThat(foto(jdbc, intento)).isEqualTo(foto);
	}

	@Test
	void un_intento_que_no_esta_en_correccion_es_409() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Teorico.publicado(curso, Map.of(), Teorico.entrada(Teorico.cargar(curso.docente(),
				curso.cohorte().id(), Teorico.verdaderoFalso("VF", true, 0)), 100));
		UUID abierto = Desafios.id(Desafios.abrir(curso.alumno(), desafio).expectStatus().isCreated());

		problema(guardar(curso.docente(), abierto, 1, 1), 409, "conflict");
		Desafios.entregar(curso.alumno(), abierto).expectStatus().isOk();
		problema(guardar(curso.docente(), abierto, 1, 1), 409, "conflict");
	}
}
