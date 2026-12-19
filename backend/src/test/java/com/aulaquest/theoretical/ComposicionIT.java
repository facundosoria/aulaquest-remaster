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
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.list;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.put;
import static com.aulaquest.theoretical.Teorico.BASE;
import static com.aulaquest.theoretical.Teorico.cargar;
import static com.aulaquest.theoretical.Teorico.componer;
import static com.aulaquest.theoretical.Teorico.componerCon;
import static com.aulaquest.theoretical.Teorico.composicion;
import static com.aulaquest.theoretical.Teorico.entrada;
import static org.assertj.core.api.Assertions.assertThat;

/** La composición de un desafío teórico (criterios 5 a 8). */
@IntegrationTest
class ComposicionIT {

	private final TestOrganizations organizations;
	private final Desafios desafios;

	@Autowired
	ComposicionIT(TestOrganizations organizations, AccountService accounts, RestTestClient http) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
	}

	/** Criterio 5: cuatro de 25 se publican; sin composición, 409 con NO_COMPOSITION. */
	@Test
	void con_la_composicion_el_desafio_se_publica_y_sin_ella_no() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID sinComponer = Desafios.crear(curso.docente(), cohorte, Map.of());
		Desafios.publicar(curso.docente(), sinComponer).expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(Desafios.PROBLEM + "content-not-ready")
				.jsonPath("$.reason").isEqualTo("NO_COMPOSITION");

		UUID desafio = Desafios.crear(curso.docente(), cohorte, Map.of());
		Map<String, Object> compuesta = body(componerCon(curso.docente(), desafio, entrada(nueva(curso, "P1"), 25),
				entrada(nueva(curso, "P2"), 25), entrada(nueva(curso, "P3"), 25), entrada(nueva(curso, "P4"), 25))
				.expectStatus().isOk());

		assertThat(compuesta).containsEntry("frozen", false);
		assertThat(Desafios.items(get(curso.docente(), BASE + "/cohorts/{id}/questions", cohorte))).hasSize(4);
		assertThat(body(Desafios.publicar(curso.docente(), desafio).expectStatus().isOk()))
				.containsEntry("status", "PUBLISHED");
		assertThat(body(get(curso.docente(), BASE + "/challenges/{id}/composition", desafio)))
				.containsEntry("frozen", true).satisfies(c -> assertThat(c.get("frozenAt")).isNotNull());
	}

	/** Criterio 6: lo que no suma 100, se repite, es de otra cohorte, está borrado o arma mal un grupo, 400. */
	@Test
	void una_composicion_que_no_cumple_las_reglas_da_400_y_33_33_33_34_pasa() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of());
		UUID a = nueva(curso, "A");
		UUID b = nueva(curso, "B");
		UUID c = nueva(curso, "C");
		UUID d = nueva(curso, "D");
		UUID borrada = nueva(curso, "Borrada");
		curso.docente().delete().uri(BASE + "/questions/{id}", borrada).exchange().expectStatus().isNoContent();
		Desafios.Cohorte otraCohorte = Desafios.cohorteActiva(curso.docente());
		UUID deOtraCohorte = cargar(curso.docente(), otraCohorte.id(), Teorico.verdaderoFalso("Otra cohorte", true, 0));

		for (Map<String, Object> mala : List.of(
				composicion(List.of(entrada(a, 50), entrada(b, 49)), List.of()),
				composicion(List.of(entrada(a, 50), entrada(a, 50)), List.of()),
				composicion(List.of(entrada(a, 50), entrada(deOtraCohorte, 50)), List.of()),
				composicion(List.of(entrada(a, 50), entrada(borrada, 50)), List.of()),
				composicion(List.of(entrada(a, 50), entrada(b, 25, "g"), entrada(c, 25, "g")),
						List.of(Map.of("key", "g", "drawCount", 2))),
				composicion(List.of(entrada(a, 50), entrada(b, 25, "g"), entrada(c, 30, "g"), entrada(d, 25, "g")),
						List.of(Map.of("key", "g", "drawCount", 2))),
				composicion(List.of(entrada(a, 0), entrada(b, 100)), List.of()),
				composicion(List.of(entrada(a, 50.001), entrada(b, 49.999)), List.of()))) {
			problema(componer(curso.docente(), desafio, mala), 400, "validation-error");
		}
		assertThat(body(get(curso.docente(), BASE + "/challenges/{id}/composition", desafio).expectStatus().isNotFound()))
				.containsEntry("type", Desafios.PROBLEM + "not-found");

		componerCon(curso.docente(), desafio, entrada(a, 33.33), entrada(b, 33.33), entrada(c, 33.34)).expectStatus().isOk();
		// Un grupo de 3 que sortea 2, de 25 cada una, más una fija de 50: cada intento suma 100.
		componer(curso.docente(), desafio, composicion(List.of(entrada(a, 50), entrada(b, 25, "g"), entrada(c, 25, "g"),
				entrada(d, 25, "g")), List.of(Map.of("key", "g", "drawCount", 2)))).expectStatus().isOk();
		assertThat(BancoIT.entradas(curso.docente(), desafio)).hasSize(4);
	}

	/** Criterio 7: publicado, no se compone; editar el banco después no cambia lo que ve el intento. */
	@Test
	void publicar_congela_y_editar_el_banco_no_cambia_lo_que_ven_los_intentos() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID pregunta = cargar(curso.docente(), curso.cohorte().id(), Teorico.verdaderoFalso("Antes de editar", true, 0));
		UUID desafio = Teorico.publicado(curso, Map.of(), entrada(pregunta, 100));

		problema(componerCon(curso.docente(), desafio, entrada(pregunta, 100)), 409, "conflict");
		put(curso.docente(), BASE + "/questions/{id}", Teorico.verdaderoFalso("Después de editar", false, 0), pregunta)
				.expectStatus().isOk();

		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(list(Teorico.preguntas(curso.alumno(), intento).expectStatus().isOk()))
				.extracting(p -> p.get("statement")).containsExactly("Antes de editar");
		assertThat(BancoIT.entradas(curso.docente(), desafio)).singleElement()
				.satisfies(e -> assertThat(e).containsEntry("versionNumber", 1).containsEntry("statement", "Antes de editar"));
		// Lo entrega bien con la clave de la versión 1 (true), no con la de la 2 (false).
		Teorico.responder(curso.alumno(), intento, 1, Map.of("value", true)).expectStatus().isOk();
		assertThat(body(Desafios.entregar(curso.alumno(), intento).expectStatus().isOk())).containsEntry("score", 100.0);
	}

	/** Criterio 8: solo lectura y el administrador no componen, pero ven; el alumno no ve. */
	@Test
	void solo_lectura_y_el_admin_ven_la_composicion_con_las_claves_y_no_la_cambian() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID pregunta = cargar(curso.docente(), curso.cohorte().id(), Teorico.respuestaCorta("¿Hortaliza?", "zanahoria"));
		UUID desafio = Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of());
		componerCon(curso.docente(), desafio, entrada(pregunta, 100)).expectStatus().isOk();
		Desafios.Cuenta lector = desafios.cuenta(escuela, Role.PROFESSOR, "Lector");
		Desafios.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");
		Desafios.Cuenta sinPapel = desafios.cuenta(escuela, Role.PROFESSOR, "Ajeno");
		RestTestClient admin = escuela.as(Role.ADMIN);

		for (RestTestClient quien : List.of(lector.client(), admin)) {
			problema(componerCon(quien, desafio, entrada(pregunta, 100)), 403, "forbidden");
			assertThat(BancoIT.entradas(quien, desafio)).singleElement()
					.satisfies(e -> assertThat(e.get("answerKey")).isEqualTo(Map.of("accepted", List.of("zanahoria"),
							"typoTolerance", false)));
		}
		problema(componerCon(sinPapel.client(), desafio, entrada(pregunta, 100)), 403, "forbidden");
		problema(get(sinPapel.client(), BASE + "/challenges/{id}/composition", desafio), 403, "forbidden");
		problema(get(curso.alumno(), BASE + "/challenges/{id}/composition", desafio), 403, "forbidden");
		problema(componerCon(curso.alumno(), desafio, entrada(pregunta, 100)), 403, "forbidden");
	}

	private static UUID nueva(Desafios.Curso curso, String enunciado) {
		return cargar(curso.docente(), curso.cohorte().id(), Teorico.verdaderoFalso(enunciado, true, 0));
	}
}
