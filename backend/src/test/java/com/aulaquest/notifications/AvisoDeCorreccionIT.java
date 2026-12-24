package com.aulaquest.notifications;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.challenges.spi.event.AttemptCorrected;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.notifications.application.Inbox;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** El aviso de una nota que cambió ({@code challenges-notas/spec.md}, criterio 21). */
@IntegrationTest
class AvisoDeCorreccionIT {

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final Avisos avisos;
	private final DesafiosIT.Contenido contenido;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;

	@Autowired
	AvisoDeCorreccionIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, Inbox inbox,
			JdbcTemplate jdbc, DesafiosIT.Contenido contenido, ApplicationEventPublisher events,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.avisos = new Avisos(inbox, jdbc);
		this.contenido = contenido;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void cada_cambio_avisa_una_vez_al_alumno_sin_la_nota_el_motivo_ni_quien() {
		Avisos.Curso curso = Avisos.curso(desafios, organizations.create(), "Álgebra 2027");
		UUID desafio = publicar(curso, "Matrices");
		UUID intento = UUID.fromString((String) Desafios.intentar(curso.ana().client(), desafio).get("id"));

		cambiar(curso, intento, "corrections",
				Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "score", 35, "reason", "Primera"));
		UUID segunda = UUID.randomUUID();
		cambiar(curso, intento, "corrections",
				Map.of("id", segunda, "expectedRevision", 1, "score", 45, "reason", "Segunda"));
		UUID anulacion = UUID.randomUUID();
		cambiar(curso, intento, "annulment", Map.of("id", anulacion, "expectedRevision", 2, "reason", "Tercera"));

		assertThat(cambios(curso)).extracting(a -> a.get("title"))
				.containsExactly("Cambió tu nota en Matrices", "Cambió tu nota en Matrices",
						"Anularon tu intento de Matrices");
		assertThat(cambios(curso)).allSatisfy(aviso -> {
			assertThat(aviso).containsEntry("link", "/attempts/" + intento + "/review");
			assertThat((String) aviso.get("body")).contains("Matrices")
					.doesNotContain("35", "45", "Primera", "Segunda", "Tercera");
		});
		assertThat(cambios(curso)).extracting(a -> a.get("reference_id")).contains(segunda, anulacion);
		assertThat(avisos.de(curso.beto().id())).extracting(a -> a.get("kind")).containsExactly("CHALLENGE_PUBLISHED");
		assertThat(avisos.de(curso.docenteId())).isEmpty();

		// El mismo evento otra vez no avisa de nuevo; y el pedido repetido tampoco.
		publicarEvento(curso, new AttemptCorrected(curso.escuela().id(), intento, segunda, curso.cohorte().id(),
				desafio, curso.ana().id(), false, Instant.now()));
		cambiar(curso, intento, "annulment", Map.of("id", anulacion, "expectedRevision", 2, "reason", "Tercera"));

		assertThat(cambios(curso)).extracting(a -> a.get("kind"), a -> a.get("reference_id")).hasSize(3)
				.contains(tuple("ATTEMPT_CORRECTED", segunda), tuple("ATTEMPT_CORRECTED", anulacion));
	}

	@Test
	void un_aviso_que_no_se_puede_guardar_no_le_lanza_a_quien_publico() {
		Avisos.Curso curso = Avisos.curso(desafios, organizations.create(), "Álgebra 2027");
		UUID desafio = publicar(curso, "Matrices");

		publicarEvento(curso, new AttemptCorrected(curso.escuela().id(), UUID.randomUUID(), UUID.randomUUID(),
				curso.cohorte().id(), desafio, null, false, Instant.now()));

		assertThat(cambios(curso)).isEmpty();
	}

	private List<Map<String, Object>> cambios(Avisos.Curso curso) {
		return avisos.de(curso.ana().id()).stream().filter(aviso -> "ATTEMPT_CORRECTED".equals(aviso.get("kind")))
				.toList();
	}

	private static void cambiar(Avisos.Curso curso, UUID intento, String que, Map<String, Object> pedido) {
		Desafios.post(curso.docente(), Desafios.BASE + "/attempts/{id}/" + que, pedido, intento).expectStatus().isOk();
	}

	private UUID publicar(Avisos.Curso curso, String titulo) {
		UUID desafio = Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of("title", titulo));
		contenido.programar(desafio);
		Desafios.publicar(curso.docente(), desafio).expectStatus().isOk();
		return desafio;
	}

	private void publicarEvento(Avisos.Curso curso, Object evento) {
		TenantScope.run(curso.escuela().id(), () -> transaction.executeWithoutResult(tx -> events.publishEvent(evento)));
	}
}
