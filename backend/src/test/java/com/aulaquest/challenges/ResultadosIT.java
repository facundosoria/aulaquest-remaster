package com.aulaquest.challenges;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.challenges.spi.event.ChallengeResultChanged;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.BASE;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.items;
import static com.aulaquest.challenges.Desafios.list;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** El resultado de cada alumno en cada desafío (criterios 21 y 22). */
@IntegrationTest
class ResultadosIT {

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final DesafiosIT.Contenido contenido;
	private final DesafiosIT.Oyente oyente;

	@Autowired
	ResultadosIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			DesafiosIT.Contenido contenido, DesafiosIT.Oyente oyente) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.contenido = contenido;
		this.oyente = oyente;
	}

	/** Criterio 21 con LAST: en curso, desaprobado (40) y aprobado con una vida (70), con nota 70. */
	@Test
	void con_last_el_resultado_pasa_de_en_curso_a_desaprobado_y_a_aprobado() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("countedAttempt", "LAST"), 40, 70);

		intentar(curso.alumno(), desafio);
		assertThat(mio(curso, desafio)).containsEntry("status", "FAILED").containsEntry("countedScore", 40.0)
				.containsEntry("attempts", 1);
		assertThat(intentar(curso.alumno(), desafio)).containsEntry("lifeAtStake", true).containsEntry("passed", true);

		assertThat(mio(curso, desafio)).containsEntry("status", "PASSED").containsEntry("countedScore", 70.0)
				.containsEntry("attempts", 2).containsEntry("firstNames", null);
		assertThat(mio(curso, desafio).get("firstPassedAt")).isNotNull();
		assertThat(oyente.resultados(desafio, curso.alumnoId()))
				.extracting(ChallengeResultChanged::previousStatus, ChallengeResultChanged::status)
				.containsExactly(tuple(null, ChallengeResultStatus.IN_PROGRESS),
						tuple(ChallengeResultStatus.IN_PROGRESS, ChallengeResultStatus.FAILED),
						tuple(ChallengeResultStatus.FAILED, ChallengeResultStatus.PASSED));
	}

	/** Criterio 21 con BEST: 90 y después 70 (sin recompensa) dejan 90. */
	@Test
	void con_best_cuenta_la_mejor_nota() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("retries", 1), 90, 70);
		intentar(curso.alumno(), desafio);
		assertThat(intentar(curso.alumno(), desafio)).containsEntry("coinsAwarded", 0);

		assertThat(mio(curso, desafio)).containsEntry("status", "PASSED").containsEntry("countedScore", 90.0)
				.containsEntry("attempts", 2);
	}

	/** Criterio 22: el docente ve una fila por alumno con nombre y legajo; el alumno, solo lo suyo. */
	@Test
	void el_docente_ve_los_resultados_del_desafio_y_el_alumno_los_suyos() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of(), 80, 30);
		Desafios.Cuenta otro = desafios.cuenta(escuela, Role.STUDENT, "Segundo");
		Desafios.validado(curso.docente(), otro.client(), curso.cohorte(), "S-2");
		Desafios.Cuenta sinIntentos = desafios.cuenta(escuela, Role.STUDENT, "Tercero");
		Desafios.validado(curso.docente(), sinIntentos.client(), curso.cohorte(), "S-3");
		intentar(curso.alumno(), desafio);
		intentar(otro.client(), desafio);

		List<Map<String, Object>> filas = items(get(curso.docente(), BASE + "/challenges/{id}/results", desafio)
				.expectStatus().isOk());
		assertThat(filas).extracting(f -> f.get("studentId"), f -> f.get("lastNames"), f -> f.get("status"))
				.containsExactlyInAnyOrder(tuple(curso.alumnoId().toString(), "STUDENT", "PASSED"),
						tuple(otro.id().toString(), "Segundo", "FAILED"));
		assertThat(filas).filteredOn(f -> f.get("studentId").equals(otro.id().toString())).singleElement()
				.satisfies(f -> assertThat(f).containsEntry("studentNumber", "S-2"));
		assertThat(filas).allSatisfy(f -> assertThat(f.get("firstNames")).isNotNull())
				.allSatisfy(f -> assertThat(f.get("studentNumber")).isNotNull());

		assertThat(list(get(otro.client(), BASE + "/cohorts/{id}/results/me", curso.cohorte().id()).expectStatus().isOk()))
				.singleElement().satisfies(f -> assertThat(f).containsEntry("studentId", otro.id().toString())
						.containsEntry("status", "FAILED").containsEntry("lastNames", null));
		assertThat(list(get(sinIntentos.client(), BASE + "/cohorts/{id}/results/me", curso.cohorte().id()))).isEmpty();

		problema(get(curso.alumno(), BASE + "/challenges/{id}/results", desafio), 403, "forbidden");
		Desafios.Cuenta sinPapel = desafios.cuenta(escuela, Role.PROFESSOR, "Ajeno");
		problema(get(sinPapel.client(), BASE + "/challenges/{id}/results", desafio), 403, "forbidden");
		assertThat(items(get(escuela.as(Role.ADMIN), BASE + "/challenges/{id}/results", desafio))).hasSize(2);
	}

	private Map<String, Object> mio(Desafios.Curso curso, UUID desafio) {
		return list(get(curso.alumno(), BASE + "/cohorts/{id}/results/me", curso.cohorte().id()).expectStatus().isOk())
				.stream().filter(r -> r.get("challengeId").equals(desafio.toString())).findFirst().orElseThrow();
	}
}
