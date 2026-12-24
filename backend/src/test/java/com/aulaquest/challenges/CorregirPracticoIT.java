package com.aulaquest.challenges;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.application.GradeCorrector;
import com.aulaquest.challenges.domain.rules.GradeNotice;
import com.aulaquest.challenges.spi.AttemptCompletion;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.challenges.spi.event.AttemptCorrected;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;

import static com.aulaquest.challenges.Correcciones.id;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.intentar;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Corregir la nota de un práctico (criterios 23 a 25, 28 y 29, sin la planilla ni las revisiones). */
@IntegrationTest
@RecordApplicationEvents
class CorregirPracticoIT {

	private final TestOrganizations organizations;
	private final ContenidoPractico practico;
	private final DesafiosIT.Contenido teorico;
	private final JdbcTemplate jdbc;
	private final Correccion correccion;
	private final Correcciones notas;

	@Autowired
	private ApplicationEvents eventos;

	@Autowired
	CorregirPracticoIT(TestOrganizations organizations, ContenidoPractico practico, DesafiosIT.Contenido teorico,
			GradeCorrector corrector, AttemptCompletion completion, AttemptLocks locks, AttemptDirectory directory,
			PlatformTransactionManager transactions, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.practico = practico;
		this.teorico = teorico;
		this.jdbc = jdbc;
		this.correccion = new Correccion(completion, locks, directory, transactions, jdbc);
		this.notas = new Correcciones(corrector, jdbc, transactions);
	}

	/** Criterios 23 y 24: lo que diga después el corrector no pisa al docente. */
	@Test
	void el_docente_baja_la_nota_automatica_y_el_resultado_del_corrector_que_llega_despues_no_la_pisa() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Correccion.practicoPublicado(curso, practico, Map.of("coins", 100), 100);
		UUID a = Desafios.id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		practico.programar(desafio).notaPendiente();
		entregar(curso.alumno(), a).expectStatus().isOk();
		correccion.completar(curso.escuela().id(), a);

		GradeCorrector.Correction hecho = notas.corregir(curso, a, "0");

		assertThat(hecho.coinsMoved()).isEqualByComparingTo("-100");
		assertThat(hecho.before().gradeNotice()).isEqualTo(GradeNotice.ORIENTATIVE);
		assertThat(hecho.after().gradeNotice()).isNull();
		correccion.completar(curso.escuela().id(), a);
		assertThat(body(entregar(curso.alumno(), a).expectStatus().isOk())).containsEntry("passed", false);
		assertThat(notas.intento(a)).containsEntry("score", "0.00").containsEntry("revision", 1);
		assertThat(notas.ajustes(a)).isEqualTo(1);
		assertThat(correccion.asientosDeMonedas(a)).isEqualTo(1);
		assertThat(eventos.stream(AttemptCorrected.class).filter(e -> e.attemptId().equals(a))).hasSize(1);
		// La segunda corrección ya parte de una nota del docente: sin aviso.
		assertThat(notas.corregir(curso, a, "90").before().gradeNotice()).isNull();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 25. */
	@Test
	void en_correccion_no_se_pone_la_nota_a_mano() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Correccion.practicoPublicado(curso, practico, Map.of(), 100);
		practico.programar(desafio).notaPendiente();
		UUID a = Desafios.id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		entregar(curso.alumno(), a).expectStatus().isOk();

		assertThatThrownBy(() -> notas.corregir(curso, a, "80")).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));

		assertThat(correccion.fila(a)).containsEntry("status", "OPEN");
		assertThat(notas.revisiones(a)).isZero();
	}

	/** Criterio 29: el aviso se va de los resultados y del intento cuando la nota que muestran es del docente. */
	@Test
	void el_aviso_se_va_del_intento_y_de_los_resultados_solo_cuando_la_nota_es_del_docente() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Correccion.practicoPublicado(curso, practico, Map.of(), 70, 90);
		UUID a = id(intentar(curso.alumno(), desafio));
		UUID b = id(intentar(curso.alumno(), desafio));

		notas.corregir(curso, a, "80");

		// Cuenta la mejor, que es la de B y sigue siendo automática.
		assertThat(avisoDeResultados(curso, desafio)).isEqualTo("ORIENTATIVE");
		assertThat(aviso(curso, a)).isNull();
		assertThat(aviso(curso, b)).isEqualTo("ORIENTATIVE");
		notas.corregir(curso, a, "95");
		assertThat(avisoDeResultados(curso, desafio)).isNull();
		// Un teórico nunca lo lleva.
		UUID otro = Desafios.publicado(curso, teorico, Map.of(), 70);
		assertThat(aviso(curso, id(intentar(curso.alumno(), otro)))).isNull();
	}

	private Object aviso(Desafios.Curso curso, UUID intento) {
		return body(Desafios.get(curso.docente(), Desafios.BASE + "/attempts/{id}", intento).expectStatus().isOk())
				.get("gradeNotice");
	}

	private Object avisoDeResultados(Desafios.Curso curso, UUID desafio) {
		return Desafios.items(Desafios.get(curso.docente(), Desafios.BASE + "/challenges/{id}/results", desafio)
				.expectStatus().isOk()).getFirst().get("gradeNotice");
	}
}
