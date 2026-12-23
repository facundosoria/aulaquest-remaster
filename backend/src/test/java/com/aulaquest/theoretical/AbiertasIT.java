package com.aulaquest.theoretical;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.list;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.cargarPedido;
import static com.aulaquest.theoretical.Teorico.entrada;
import static com.aulaquest.theoretical.Teorico.pregunta;
import static com.aulaquest.theoretical.Teorico.responder;
import static com.aulaquest.theoretical.Teorico.revision;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * La pregunta abierta en el banco ({@code docs/specs/theoretical-correccion}, criterios 1 y 2) y en un desafío
 * publicado.
 */
@IntegrationTest
class AbiertasIT {

	private static final String RUBRICA = "rubrica-que-el-alumno-no-ve";

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	AbiertasIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void el_docente_carga_una_abierta_con_y_sin_consigna_y_rubrica() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		cargar(curso.docente(), cohorte, abierta("Sin nada", Map.of(), Map.of()));
		cargar(curso.docente(), cohorte, abierta("En el borde", Map.of("instructions", "한".repeat(5_000)),
				Map.of("rubric", "한".repeat(5_000))));

		problema(cargarPedido(curso.docente(), cohorte,
				abierta("Larga", Map.of(), Map.of("rubric", "a".repeat(5_001)))), 400, "validation-error");
		problema(cargarPedido(curso.docente(), cohorte,
				abierta("Con otro campo", Map.of("hint", "x"), Map.of())), 400, "validation-error");
	}

	@Test
	void se_publica_un_desafio_con_abiertas_tambien_dentro_de_un_grupo() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID automatica = cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("VF", true, 0));
		UUID una = cargar(curso.docente(), cohorte, abierta("Una", Map.of(), Map.of()));
		UUID otra = cargar(curso.docente(), cohorte, abierta("Otra", Map.of(), Map.of()));
		UUID desafio = Desafios.crear(curso.docente(), cohorte, Map.of());
		Teorico.componer(curso.docente(), desafio, Teorico.composicion(
				List.of(entrada(automatica, 50), entrada(una, 50, "g"), entrada(otra, 50, "g")),
				List.of(Map.of("key", "g", "drawCount", 1)))).expectStatus().isOk();

		Desafios.publicar(curso.docente(), desafio).expectStatus().isOk();

		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(list(Teorico.preguntas(curso.alumno(), intento).expectStatus().isOk()))
				.extracting(p -> p.get("type")).containsExactly("TRUE_FALSE", "OPEN_ANSWER");
	}

	@Test
	void el_alumno_ve_la_consigna_guarda_hasta_5000_y_nunca_recibe_la_rubrica() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID abierta = cargar(curso.docente(), cohorte,
				abierta("Abierta", Map.of("instructions", "Con tus palabras"), Map.of("rubric", RUBRICA)));
		UUID desafio = Teorico.publicado(curso, Map.of("approvalThreshold", 50),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("VF", true, 0)), 50),
				entrada(cargar(curso.docente(), cohorte, Teorico.verdaderoFalso("A cambiar", true, 0)), 50));
		cambiarEnLaBase(desafio, 2, abierta);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		String crudo = Teorico.crudo(Teorico.preguntas(curso.alumno(), intento).expectStatus().isOk());
		assertThat(crudo).contains("Con tus palabras").doesNotContain(RUBRICA).doesNotContain("answerKey");
		assertThat(list(Teorico.preguntas(curso.alumno(), intento))).element(1)
				.satisfies(p -> assertThat(p.get("payload")).isEqualTo(Map.of("instructions", "Con tus palabras")));
		responder(curso.alumno(), intento, 1, Map.of("value", true)).expectStatus().isOk();
		responder(curso.alumno(), intento, 2, Map.of("text", "\n\"".repeat(2_500))).expectStatus().isOk();
		problema(responder(curso.alumno(), intento, 2, Map.of("text", "a".repeat(5_001))), 400, "validation-error");
		// Se entrega en blanco, que es como sin responder: el intento se cierra en el momento (criterio 4 de la spec).
		responder(curso.alumno(), intento, 2, Map.of("text", "")).expectStatus().isOk();
		assertThat(body(entregar(curso.alumno(), intento).expectStatus().isOk())).containsEntry("score", 50.0);

		String revisada = Teorico.crudo(revision(curso.alumno(), intento).expectStatus().isOk());
		// La corrección es visible (la automática trae su clave) y aun así la rúbrica no sale.
		assertThat(revisada).contains("\"correctionVisible\":true").contains("answerKey").doesNotContain(RUBRICA);
		// Lo obtenido sigue la regla de las demás preguntas: de la abierta se ve (0 hasta que se corrija), sin clave.
		assertThat((List<?>) body(revision(curso.alumno(), intento)).get("questions")).element(1)
				.asInstanceOf(InstanceOfAssertFactories.MAP).containsEntry("earned", 0.0).doesNotContainKey("answerKey");
		assertThat(Teorico.crudo(revision(curso.docente(), intento).expectStatus().isOk())).contains(RUBRICA);
	}

	private static Map<String, Object> abierta(String enunciado, Object payload, Object clave) {
		return pregunta("OPEN_ANSWER", enunciado, payload, clave);
	}

	private void cambiarEnLaBase(UUID desafio, int posicion, UUID pregunta) {
		assertThat(jdbc.update("UPDATE theoretical_composition_entry SET question_version_id ="
				+ " (SELECT id FROM theoretical_question_version WHERE question_id = ?) WHERE position = ? AND composition_id ="
				+ " (SELECT id FROM theoretical_composition WHERE challenge_id = ?)", pregunta, posicion, desafio)).isEqualTo(1);
	}
}
