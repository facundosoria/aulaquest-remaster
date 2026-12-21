package com.aulaquest.notifications;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.community.spi.event.AnswerAccepted;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.notifications.application.Inbox;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterios 9 y 10: los avisos que salen de {@code community}. Los hechos son los de verdad, hechos por la API de
 * la comunidad con cuentas distintas: quien actúa sobre lo suyo no se avisa a sí mismo.
 */
@IntegrationTest
class AvisosComunidadIT {

	private static final String BASE = "/api/v1/community";

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final Avisos avisos;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;

	@Autowired
	AvisosComunidadIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, Inbox inbox,
			JdbcTemplate jdbc, ApplicationEventPublisher events, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.avisos = new Avisos(inbox, jdbc);
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 9: respuesta, comentario, respuesta aceptada, validada y contenido oculto; nadie se avisa a sí mismo. */
	@Test
	void cada_hecho_de_la_comunidad_avisa_al_autor_y_quien_actua_sobre_lo_suyo_no_se_avisa() {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");
		RestTestClient ana = curso.ana().client();
		RestTestClient beto = curso.beto().client();
		UUID foro = Desafios.id(Desafios.post(curso.docente(), BASE + "/cohorts/{id}/forums", Map.of("title", "Foro"),
				curso.cohorte().id()).expectStatus().isCreated());
		UUID pregunta = Desafios.id(Desafios.post(ana, BASE + "/forums/{id}/posts", Map.of("title", "Cómo invierto una matriz",
				"body", "No me sale el ejercicio 3.", "tags", List.of()), foro).expectStatus().isCreated());

		// Ana se responde y se comenta a sí misma: nada de eso la avisa.
		Desafios.post(ana, BASE + "/posts/{id}/answers", Map.of("body", "Creo que ya lo vi"), pregunta).expectStatus()
				.isCreated();
		Desafios.post(ana, BASE + "/posts/{id}/comments", Map.of("body", "Aclaro algo"), pregunta).expectStatus().isCreated();
		assertThat(avisos.cuantos(curso.ana().id())).isZero();

		// Beto responde y comenta la pregunta: dos avisos a Ana, con el título.
		UUID respuesta = Desafios.id(Desafios.post(beto, BASE + "/posts/{id}/answers", Map.of("body", "Con la adjunta"),
				pregunta).expectStatus().isCreated());
		Desafios.post(beto, BASE + "/posts/{id}/comments", Map.of("body", "¿Probaste?"), pregunta).expectStatus()
				.isCreated();
		assertThat(avisos.de(curso.ana().id())).extracting(a -> a.get("kind"), a -> a.get("title"))
				.containsExactly(
						org.assertj.core.groups.Tuple.tuple("COMMUNITY_ANSWER", "Respondieron tu pregunta «Cómo invierto una matriz»"),
						org.assertj.core.groups.Tuple.tuple("COMMUNITY_COMMENT", "Comentaron tu pregunta «Cómo invierto una matriz»"));
		assertThat(avisos.de(curso.ana().id()).getFirst().get("link"))
				.isEqualTo("/courses/" + curso.cohorte().id() + "/community/posts/" + pregunta);

		// Ana comenta la respuesta de Beto y la acepta: dos avisos a Beto.
		Desafios.post(ana, BASE + "/answers/{id}/comments", Map.of("body", "Gracias"), respuesta).expectStatus().isCreated();
		Desafios.post(ana, BASE + "/answers/{id}/accept", Map.of(), respuesta).expectStatus().isOk();
		assertThat(avisos.de(curso.beto().id())).extracting(a -> a.get("kind"), a -> a.get("title"))
				.containsExactly(
						org.assertj.core.groups.Tuple.tuple("COMMUNITY_COMMENT", "Comentaron tu respuesta en «Cómo invierto una matriz»"),
						org.assertj.core.groups.Tuple.tuple("COMMUNITY_ANSWER_ACCEPTED", "Aceptaron tu respuesta en «Cómo invierto una matriz»"));

		// El docente valida la respuesta de Beto y oculta la pregunta de Ana.
		Desafios.post(curso.docente(), BASE + "/answers/{id}/validation", Map.of(), respuesta).expectStatus().isOk();
		Desafios.post(curso.docente(), BASE + "/posts/{id}/moderation", Map.of("action", "HIDE", "reason", "No va en el foro"),
				pregunta).expectStatus().isOk();
		assertThat(avisos.de(curso.beto().id())).extracting(a -> a.get("kind")).endsWith("COMMUNITY_VALIDATED");
		assertThat(avisos.de(curso.beto().id()).getLast().get("title"))
				.isEqualTo("Un docente validó tu respuesta en «Cómo invierto una matriz»");
		assertThat(avisos.de(curso.ana().id()).getLast()).containsEntry("kind", "COMMUNITY_HIDDEN")
				.containsEntry("title", "Ocultaron tu pregunta «Cómo invierto una matriz»");
		assertThat((String) avisos.de(curso.ana().id()).getLast().get("body")).endsWith("Motivo: No va en el foro");
		// Y quien modera no se avisa: el docente no recibió nada de todo esto.
		assertThat(avisos.cuantos(curso.docenteId())).isZero();
	}

	/**
	 * Criterio 9, la otra mitad: quien acepta, valida, oculta o resuelve algo suyo no se avisa a sí mismo. El docente
	 * valida y oculta su propia publicación, y reporta y resuelve (descartando) su propio reporte, por la API. Aceptar
	 * una respuesta propia la API no lo deja (409 en {@code community}), así que ese evento se publica a mano, como lo
	 * publicaría {@code community}.
	 */
	@Test
	void quien_acepta_valida_oculta_o_resuelve_lo_suyo_no_se_avisa() {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");
		RestTestClient docente = curso.docente();
		UUID foro = Desafios.id(Desafios.post(docente, BASE + "/cohorts/{id}/forums", Map.of("title", "Foro"),
				curso.cohorte().id()).expectStatus().isCreated());
		UUID anuncio = Desafios.id(Desafios.post(docente, BASE + "/forums/{id}/posts", Map.of("title", "Anuncio del docente",
				"body", "Mañana no hay clase.", "tags", List.of()), foro).expectStatus().isCreated());
		UUID pregunta = Desafios.id(Desafios.post(curso.ana().client(), BASE + "/forums/{id}/posts",
				Map.of("title", "Cómo invierto una matriz", "body", "No me sale el ejercicio 3.", "tags", List.of()), foro)
				.expectStatus().isCreated());

		Desafios.post(docente, BASE + "/posts/{id}/validation", Map.of(), anuncio).expectStatus().isOk();
		Desafios.post(docente, BASE + "/posts/{id}/moderation", Map.of("action", "HIDE", "reason", "Lo saco yo"), anuncio)
				.expectStatus().isOk();
		UUID reporte = Desafios.id(Desafios.post(docente, BASE + "/posts/{id}/reports", Map.of("reason", "SPAM"),
				pregunta).expectStatus().isCreated());
		Desafios.post(docente, BASE + "/reports/{id}/resolve", Map.of("status", "DISMISSED", "notes", "Era mío"), reporte)
				.expectStatus().isOk();
		UUID respuesta = UUID.randomUUID();
		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(status -> events.publishEvent(
				new AnswerAccepted(escuela.id(), curso.cohorte().id(), pregunta, "Cómo invierto una matriz", respuesta,
						curso.ana().id(), curso.ana().id(), Instant.now()))));

		assertThat(avisos.de(curso.docenteId())).as("validó, ocultó, reportó y resolvió lo suyo").isEmpty();
		assertThat(avisos.de(curso.ana().id())).as("aceptó su propia respuesta").isEmpty();
	}

	/** Criterio 10: un reporte avisa al gestor y al docente de la cohorte; no al de solo lectura ni al alumno. */
	@Test
	void un_reporte_nuevo_avisa_al_personal_con_papel_de_gestor_o_docente_y_su_resolucion_a_quien_reporto() {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");
		Desafios.Cuenta gestor = desafios.cuenta(escuela, Role.PROFESSOR, "Gestora");
		Desafios.Cuenta lector = desafios.cuenta(escuela, Role.PROFESSOR, "Lector");
		Desafios.asignar(curso.docente(), curso.cohorte(), gestor.id(), "GESTOR");
		Desafios.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");
		UUID foro = Desafios.id(Desafios.post(curso.docente(), BASE + "/cohorts/{id}/forums", Map.of("title", "Foro"),
				curso.cohorte().id()).expectStatus().isCreated());
		UUID pregunta = Desafios.id(Desafios.post(curso.ana().client(), BASE + "/forums/{id}/posts",
				Map.of("title", "Duda sobre el práctico", "body", "¿Cómo se resuelve el ejercicio 3 del práctico?",
						"tags", List.of()), foro).expectStatus().isCreated());

		UUID reporte = Desafios.id(Desafios.post(curso.beto().client(), BASE + "/posts/{id}/reports",
				Map.of("reason", "SPAM"), pregunta).expectStatus().isCreated());

		for (UUID personal : List.of(gestor.id(), curso.docenteId())) {
			assertThat(avisos.de(personal)).singleElement().satisfies(aviso -> assertThat(aviso)
					.containsEntry("kind", "COMMUNITY_REPORT")
					.containsEntry("title", "Hay un reporte nuevo en la comunidad de Álgebra 2027")
					.containsEntry("link", "/courses/" + curso.cohorte().id() + "/community/moderation")
					.containsEntry("reference_id", reporte));
		}
		assertThat(avisos.cuantos(lector.id())).as("el docente de solo lectura").isZero();
		assertThat(avisos.cuantos(curso.ana().id())).as("el alumno autor").isZero();
		assertThat(avisos.cuantos(curso.beto().id())).as("quien reportó").isZero();

		// Si reporta alguien del personal, él no se avisa y el resto sí.
		UUID segundo = Desafios.id(Desafios.post(gestor.client(), BASE + "/posts/{id}/reports", Map.of("reason", "SPAM"),
				pregunta).expectStatus().isCreated());
		assertThat(avisos.de(gestor.id())).extracting(a -> a.get("reference_id")).containsExactly(reporte);
		assertThat(avisos.de(curso.docenteId())).extracting(a -> a.get("reference_id")).containsExactly(reporte, segundo);

		// Resolverlo avisa a quien reportó, no al moderador.
		Desafios.post(curso.docente(), BASE + "/reports/{id}/resolve", Map.of("status", "RESOLVED", "notes", "Listo"),
				reporte).expectStatus().isOk();
		assertThat(avisos.de(curso.beto().id())).singleElement().satisfies(aviso -> assertThat(aviso)
				.containsEntry("kind", "COMMUNITY_REPORT_RESOLVED").containsEntry("title", "Revisaron tu reporte en «Duda sobre el práctico»")
				.containsEntry("reference_id", reporte));
		assertThat(avisos.de(curso.docenteId())).hasSize(2);
	}
}
