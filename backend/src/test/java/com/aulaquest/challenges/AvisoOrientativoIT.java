package com.aulaquest.challenges;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.BASE;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.items;
import static com.aulaquest.challenges.Desafios.list;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code grading-confianza}, criterio 36 en {@code challenges}: el personal ve que la nota automática de un práctico es
 * orientativa, en los resultados del desafío y en el intento. A un teórico, a uno sin nota y al alumno no les va.
 */
@IntegrationTest
class AvisoOrientativoIT {

	private static final String AVISO = "gradeNotice";

	private final TestOrganizations organizations;
	private final ContenidoPractico practico;
	private final DesafiosIT.Contenido teorico;

	@Autowired
	AvisoOrientativoIT(TestOrganizations organizations, ContenidoPractico practico, DesafiosIT.Contenido teorico) {
		this.organizations = organizations;
		this.practico = practico;
		this.teorico = teorico;
	}

	@Test
	void el_personal_ve_el_aviso_junto_a_la_nota_de_un_practico() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Correccion.practicoPublicado(curso, practico, Map.of(), 80);
		UUID intento = entregado(curso, desafio);

		assertThat(resultado(curso.docente(), desafio)).containsEntry("countedScore", 80.0)
				.containsEntry(AVISO, "ORIENTATIVE");
		assertThat(intento(curso.docente(), intento)).containsEntry("score", 80.0).containsEntry(AVISO, "ORIENTATIVE");
	}

	@Test
	void el_alumno_no_recibe_el_campo_en_ninguna_respuesta() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Correccion.practicoPublicado(curso, practico, Map.of(), 80);
		var abierto = body(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		UUID intento = UUID.fromString((String) abierto.get("id"));
		var entregado = body(entregar(curso.alumno(), intento).expectStatus().isOk());

		assertThat(abierto).doesNotContainKey(AVISO);
		assertThat(entregado).containsEntry("score", 80.0).doesNotContainKey(AVISO);
		assertThat(intento(curso.alumno(), intento)).containsEntry("score", 80.0).doesNotContainKey(AVISO);
		assertThat(list(get(curso.alumno(), BASE + "/challenges/{id}/attempts/me", desafio).expectStatus().isOk()))
				.singleElement().satisfies(uno -> assertThat(uno).doesNotContainKey(AVISO));
		assertThat(list(get(curso.alumno(), BASE + "/cohorts/{id}/results/me", curso.cohorte().id()).expectStatus()
				.isOk())).singleElement().satisfies(uno -> assertThat(uno).containsEntry("countedScore", 80.0)
						.doesNotContainKey(AVISO));
	}

	@Test
	void un_teorico_y_un_practico_sin_nota_no_lo_traen() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID conNota = publicado(curso, teorico, Map.of(), 80);
		UUID sinNota = Correccion.practicoPublicado(curso, practico, Map.of(), 80);
		practico.programar(sinNota).notaPendiente();
		UUID intentoTeorico = entregado(curso, conNota);
		UUID enCorreccion = id(abrir(curso.alumno(), sinNota).expectStatus().isCreated());
		entregar(curso.alumno(), enCorreccion).expectStatus().isOk();

		assertThat(resultado(curso.docente(), conNota)).containsEntry("countedScore", 80.0).doesNotContainKey(AVISO);
		assertThat(intento(curso.docente(), intentoTeorico)).containsEntry("score", 80.0).doesNotContainKey(AVISO);
		assertThat(resultado(curso.docente(), sinNota)).containsEntry("countedScore", null).doesNotContainKey(AVISO);
		assertThat(intento(curso.docente(), enCorreccion)).containsEntry("score", null)
				.containsEntry("gradingPending", true).doesNotContainKey(AVISO);
	}

	private static UUID entregado(Desafios.Curso curso, UUID desafio) {
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		entregar(curso.alumno(), intento).expectStatus().isOk();
		return intento;
	}

	private static Map<String, Object> resultado(RestTestClient quien, UUID desafio) {
		var filas = items(get(quien, BASE + "/challenges/{id}/results", desafio).expectStatus().isOk());
		assertThat(filas).hasSize(1);
		return filas.getFirst();
	}

	private static Map<String, Object> intento(RestTestClient quien, UUID intento) {
		return body(get(quien, BASE + "/attempts/{id}", intento).expectStatus().isOk());
	}
}
