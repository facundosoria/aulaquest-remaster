package com.aulaquest.theoretical;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.theoretical.Corregibles.guardar;
import static com.aulaquest.theoretical.Corregibles.puntaje;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.responder;
import static com.aulaquest.theoretical.Teorico.revision;
import static org.assertj.core.api.Assertions.assertThat;

/** La revisión de un intento con abiertas ({@code theoretical-correccion}, criterios 6 y 16). */
@IntegrationTest
class RevisionAbiertasIT {

	private static final String RUBRICA = "rubrica-que-el-alumno-no-ve";
	private static final String DEVOLUCION = "devolucion-del-docente";

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final JdbcTemplate jdbc;

	@Autowired
	RevisionAbiertasIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.jdbc = jdbc;
	}

	@Test
	void en_correccion_el_dueno_ve_sus_respuestas_sin_clave_puntos_ni_devolucion_aunque_ya_esten_guardados() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID intento = entregado(curso, desafio(curso, "ON_PASS"));
		sinLoDelDocente(curso, intento);

		guardarSinPublicar(curso, intento, 50);

		sinLoDelDocente(curso, intento);
		problema(revision(desafios.cuenta(escuela, Role.STUDENT, "Otro").client(), intento), 404, "not-found");
		assertThat(body(revision(curso.docente(), intento))).containsEntry("gradingPending", true);
	}

	@Test
	void corregido_la_devolucion_se_ve_siempre_los_puntos_segun_el_desafio_y_la_rubrica_nunca() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		for (Caso caso : List.of(new Caso("ON_PASS", 50, true), new Caso("ON_PASS", 0, false),
				new Caso("NEVER", 50, false))) {
			UUID intento = entregado(curso, desafio(curso, caso.regla()));
			guardar(curso.docente(), intento, List.of(puntaje(2, caso.puntos(), DEVOLUCION))).expectStatus().isOk();

			String crudo = Teorico.crudo(revision(curso.alumno(), intento).expectStatus().isOk());

			assertThat(crudo).contains(DEVOLUCION).doesNotContain(RUBRICA).contains("\"gradingPending\":false");
			Map<String, Object> vista = body(revision(curso.alumno(), intento));
			assertThat(vista).containsEntry("correctionVisible", caso.seVe());
			assertThat(preguntas(vista)).element(0).satisfies(p -> assertThat(p).doesNotContainKey("feedback"));
			if (caso.seVe()) {
				assertThat(preguntas(vista)).extracting(p -> p.get("earned")).containsExactly(50.0, 50.0);
			} else {
				assertThat(crudo).doesNotContain("earned").doesNotContain("answerKey");
			}
			String delPersonal = Teorico.crudo(revision(curso.docente(), intento).expectStatus().isOk());
			assertThat(delPersonal).contains(DEVOLUCION).contains(RUBRICA).contains("earned");
		}
	}

	@Test
	void lo_guardado_sin_publicar_lo_ve_otro_docente_y_con_eso_lo_publica() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID intento = entregado(curso, desafio(curso, "NEVER"));
		guardarSinPublicar(curso, intento, 37.5);
		Desafios.Cuenta otro = desafios.cuenta(escuela, Role.PROFESSOR, "Otro");
		Desafios.asignar(curso.docente(), curso.cohorte(), otro.id(), "PROFESSOR");

		Map<String, Object> abierta = preguntas(body(revision(otro.client(), intento).expectStatus().isOk())).get(1);

		assertThat(abierta).containsEntry("earned", 37.5).containsEntry("feedback", DEVOLUCION);
		assertThat(body(guardar(otro.client(), intento,
				List.of(puntaje(2, abierta.get("earned"), (String) abierta.get("feedback")))).expectStatus().isOk()))
				.containsEntry("outcome", "GRADED");
	}

	@Test
	void el_cancelado_con_la_nota_guardada_no_muestra_puntos_ni_devolucion_al_alumno() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = entregado(curso, desafio(curso, "ON_PASS"));
		guardarSinPublicar(curso, intento, 50);
		Desafios.retirar(curso.docente(), curso.inscripcion());
		assertThat(body(guardar(curso.docente(), intento, List.of(puntaje(2, 50, DEVOLUCION))).expectStatus().isOk()))
				.containsEntry("outcome", "CANCELLED");

		String crudo = Teorico.crudo(revision(curso.alumno(), intento).expectStatus().isOk());

		assertThat(crudo).doesNotContain(DEVOLUCION).doesNotContain("earned").doesNotContain(RUBRICA);
	}

	@Test
	void con_after_due_date_los_puntos_salen_recien_despues_del_vencimiento_y_la_devolucion_antes() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = desafio(curso, "AFTER_DUE_DATE");
		vencimiento(desafio, 1);
		UUID intento = entregado(curso, desafio);
		guardar(curso.docente(), intento, List.of(puntaje(2, 50, DEVOLUCION))).expectStatus().isOk();

		String antes = Teorico.crudo(revision(curso.alumno(), intento).expectStatus().isOk());
		vencimiento(desafio, -1);
		String despues = Teorico.crudo(revision(curso.alumno(), intento).expectStatus().isOk());

		assertThat(antes).contains(DEVOLUCION).doesNotContain("earned").doesNotContain("answerKey")
				.doesNotContain(RUBRICA);
		assertThat(despues).contains(DEVOLUCION).contains("earned").contains("answerKey").doesNotContain(RUBRICA);
	}

	/** Pone el vencimiento del desafío y de su versión a esos días de ahora. */
	private void vencimiento(UUID desafio, int dias) {
		java.sql.Timestamp hora = java.sql.Timestamp.from(java.time.Instant.now().plus(java.time.Duration.ofDays(dias)));
		assertThat(jdbc.update("UPDATE challenges_challenge SET due_at = ? WHERE id = ?", hora, desafio)).isEqualTo(1);
		assertThat(jdbc.update("UPDATE challenges_version SET due_at = ? WHERE challenge_id = ?", hora, desafio))
				.isEqualTo(1);
	}

	@Test
	void el_caracter_cortado_dice_que_hacer_sin_nombrar_el_campo() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = id(abrir(curso.alumno(), desafio(curso, "NEVER")).expectStatus().isCreated());

		String crudo = Teorico.crudo(curso.alumno().put()
				.uri(Teorico.BASE + "/attempts/{id}/answers/{position}", intento, 2)
				.contentType(MediaType.APPLICATION_JSON).body("{\"answer\":{\"text\":\"a \\ud83d\"}}").exchange()
				.expectStatus().isBadRequest());

		assertThat(crudo).contains("La respuesta tiene un carácter cortado").contains("guardá otra vez")
				.doesNotContain("answer.text");
	}

	private record Caso(String regla, Object puntos, boolean seVe) {
	}

	/** Verdadero o falso (1) y una abierta con rúbrica (2), 50 puntos cada una; se aprueba con 100. */
	private static UUID desafio(Desafios.Curso curso, String regla) {
		UUID cohorte = curso.cohorte().id();
		return Teorico.publicado(curso, Map.of("correctionRelease", regla, "approvalThreshold", 100, "retries", 3),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("VF", true, 0)), 50),
				entrada(cargar(curso.docente(), cohorte,
						Teorico.pregunta("OPEN_ANSWER", "Abierta", Map.of(), Map.of("rubric", RUBRICA))), 50));
	}

	private static UUID entregado(Desafios.Curso curso, UUID desafio) {
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		responder(curso.alumno(), intento, 1, Map.of("value", true)).expectStatus().isOk();
		responder(curso.alumno(), intento, 2, Map.of("text", "mi-respuesta")).expectStatus().isOk();
		entregar(curso.alumno(), intento).expectStatus().isOk();
		return intento;
	}

	private void sinLoDelDocente(Desafios.Curso curso, UUID intento) {
		String crudo = Teorico.crudo(revision(curso.alumno(), intento).expectStatus().isOk());
		assertThat(crudo).contains("mi-respuesta").contains("\"gradingPending\":true")
				.contains("\"correctionVisible\":false").doesNotContain("answerKey").doesNotContain("earned")
				.doesNotContain("feedback").doesNotContain(DEVOLUCION).doesNotContain(RUBRICA);
	}

	/** La publicación falla por una restricción puesta solo para este intento: como una caída entre las dos. */
	private void guardarSinPublicar(Desafios.Curso curso, UUID intento, Object puntos) {
		jdbc.execute("ALTER TABLE challenges_attempt ADD CONSTRAINT falla_al_revisar CHECK (id <> '" + intento
				+ "' OR status = 'OPEN') NOT VALID");
		try {
			assertThat(guardar(curso.docente(), intento, List.of(puntaje(2, puntos, DEVOLUCION))).returnResult()
					.getStatus().isError()).isTrue();
		} finally {
			jdbc.execute("ALTER TABLE challenges_attempt DROP CONSTRAINT falla_al_revisar");
		}
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> preguntas(Map<String, Object> revision) {
		return (List<Map<String, Object>>) revision.get("questions");
	}
}
