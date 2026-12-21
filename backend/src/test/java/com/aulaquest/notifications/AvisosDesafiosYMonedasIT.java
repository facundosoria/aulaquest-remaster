package com.aulaquest.notifications;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.economy.spi.event.CoinsMoved;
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
 * Criterios 6 a 8: los avisos que salen de {@code challenges} y de {@code economy}. Los hechos son los de verdad
 * (el docente publica un desafío, el alumno lo entrega, el docente da y anula monedas por la API); solo lo que la
 * API no permite hacer se publica a mano como evento, en una transacción de prueba.
 */
@IntegrationTest
class AvisosDesafiosYMonedasIT {

	private static final String COINS = "/api/v1/economy/cohorts/{cohortId}/coin-grants";

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final Avisos avisos;
	private final DesafiosIT.Contenido contenido;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;

	@Autowired
	AvisosDesafiosYMonedasIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, Inbox inbox,
			JdbcTemplate jdbc, DesafiosIT.Contenido contenido, ApplicationEventPublisher events,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.avisos = new Avisos(inbox, jdbc);
		this.contenido = contenido;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 6. */
	@Test
	void un_desafio_publicado_avisa_a_cada_alumno_validado_y_a_nadie_mas() {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");

		UUID desafio = publicar(curso, "Matrices");

		for (Desafios.Cuenta alumno : List.of(curso.ana(), curso.beto())) {
			assertThat(avisos.de(alumno.id())).singleElement().satisfies(aviso -> {
				assertThat(aviso).containsEntry("kind", "CHALLENGE_PUBLISHED")
						.containsEntry("title", "Nuevo desafío en Álgebra 2027: Matrices")
						.containsEntry("link", "/courses/" + curso.cohorte().id() + "/challenges/" + desafio)
						.containsEntry("reference_id", desafio);
				assertThat((String) aviso.get("body")).contains("Matrices", "Álgebra 2027");
			});
		}
		assertThat(avisos.cuantos(curso.pendiente().id())).as("el pendiente no cursa todavía").isZero();
		assertThat(avisos.cuantos(curso.docenteId())).as("el docente publica, no se avisa").isZero();
		// Y el alumno lo ve en su campana, por la API.
		curso.ana().client().get().uri("/api/v1/notifications/unread-count").exchange().expectStatus().isOk()
				.expectBody().jsonPath("$.count").isEqualTo(1);
		curso.ana().client().get().uri("/api/v1/notifications").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.items[0].title").isEqualTo("Nuevo desafío en Álgebra 2027: Matrices");
	}

	/** Criterio 7: el aviso del intento corregido lleva el número y el título, no la nota; solo a su alumno. */
	@Test
	void un_intento_corregido_avisa_a_su_alumno_con_el_numero_y_el_titulo() {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");
		UUID desafio = publicar(curso, "Matrices");

		Map<String, Object> intento = Desafios.intentar(curso.ana().client(), desafio);

		UUID intentoId = UUID.fromString((String) intento.get("id"));
		List<Map<String, Object>> avisosDeAna = avisos.de(curso.ana().id()).stream()
				.filter(aviso -> "ATTEMPT_GRADED".equals(aviso.get("kind"))).toList();
		assertThat(avisosDeAna).singleElement().satisfies(aviso -> {
			assertThat(aviso).containsEntry("title", "Tu intento 1 de Matrices ya está corregido")
					.containsEntry("link", "/attempts/" + intentoId + "/review").containsEntry("reference_id", intentoId);
			assertThat((String) aviso.get("body")).doesNotContain("100");
		});
		assertThat(avisos.de(curso.beto().id())).extracting(aviso -> aviso.get("kind"))
				.as("el otro alumno solo tiene el aviso del desafío").containsExactly("CHALLENGE_PUBLISHED");
		assertThat(avisos.de(curso.docenteId())).isEmpty();
		// El premio del desafío movió monedas, y eso no avisa.
		assertThat(avisos.de(curso.ana().id())).extracting(aviso -> aviso.get("kind"))
				.doesNotContain("COINS_GRANTED", "COINS_REMOVED", "COINS_GRANT_VOIDED");
	}

	/** Criterio 8: un ajuste de 50 monedas y su anulación dan dos avisos; también quitar. */
	@Test
	@SuppressWarnings("unchecked")
	void un_ajuste_manual_de_monedas_y_su_anulacion_avisan_al_alumno() {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");
		UUID alumno = curso.ana().id();

		UUID entrada = UUID.fromString((String) ((List<Map<String, Object>>) Desafios
				.body(ajuste(curso, "CREDIT", 50, alumno).expectStatus().isCreated()).get("applied")).getFirst()
				.get("entryId"));
		Desafios.post(curso.docente(), COINS + "/entries/{entryId}/void", Map.of("voidId", UUID.randomUUID()),
				curso.cohorte().id(), entrada).expectStatus().isCreated();
		ajuste(curso, "CREDIT", 20, alumno).expectStatus().isCreated();
		ajuste(curso, "DEBIT", 5, alumno).expectStatus().isCreated();

		assertThat(avisos.de(alumno)).extracting(aviso -> aviso.get("kind"), aviso -> aviso.get("title"))
				.containsExactly(
						org.assertj.core.groups.Tuple.tuple("COINS_GRANTED", "Recibiste 50 monedas en Álgebra 2027"),
						org.assertj.core.groups.Tuple.tuple("COINS_GRANT_VOIDED", "Se anuló un ajuste de monedas en Álgebra 2027"),
						org.assertj.core.groups.Tuple.tuple("COINS_GRANTED", "Recibiste 20 monedas en Álgebra 2027"),
						org.assertj.core.groups.Tuple.tuple("COINS_REMOVED", "Te quitaron 5 monedas en Álgebra 2027"));
		assertThat(avisos.de(alumno)).allSatisfy(aviso -> assertThat(aviso)
				.containsEntry("link", "/accounting/" + curso.cohorte().id()));
		assertThat(avisos.de(alumno).get(1).get("body").toString()).contains("-50");
		assertThat(avisos.cuantos(curso.beto().id())).as("el ajuste fue a uno solo").isZero();
	}

	/**
	 * Lo que no avisa: una compra, el premio de un desafío, un tipo de asiento que nadie decidió y quien se da
	 * monedas a sí mismo. Se publican a mano porque la API de {@code economy} no los hace con ese alumno.
	 */
	@Test
	void una_compra_un_premio_un_tipo_desconocido_y_el_autoajuste_no_avisan() {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");
		UUID alumno = curso.ana().id();

		for (String tipo : List.of("PURCHASE_DEBIT", "CHALLENGE_CREDIT", "ALGO_NUEVO")) {
			publicar(escuela, coins(curso, tipo, alumno, curso.docenteId()));
		}
		publicar(escuela, coins(curso, "MANUAL_GRANT_CREDIT", alumno, alumno));
		assertThat(avisos.cuantos(alumno)).isZero();

		// Con otro actor, el mismo asiento sí avisa: lo de arriba es por el tipo y el actor, no por el armado del evento.
		UUID entrada = UUID.randomUUID();
		publicar(escuela, new CoinsMoved(escuela.id(), curso.cohorte().id(), alumno, entrada, "MANUAL_GRANT_CREDIT",
				new BigDecimal("50"), new BigDecimal("50"), curso.docenteId(), Instant.now()));
		assertThat(avisos.cuantos(alumno)).isEqualTo(1);
		// Un sistema que no tiene actor (null) también avisa: no hay a quién saltear.
		publicar(escuela, new CoinsMoved(escuela.id(), curso.cohorte().id(), alumno, UUID.randomUUID(),
				"MANUAL_GRANT_DEBIT", new BigDecimal("-5.50"), new BigDecimal("44.50"), null, Instant.now()));
		assertThat(avisos.de(alumno)).extracting(aviso -> aviso.get("title")).contains("Te quitaron 5.5 monedas en Álgebra 2027");
	}

	private UUID publicar(Avisos.Curso curso, String titulo) {
		UUID desafio = Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of("title", titulo));
		contenido.programar(desafio);
		Desafios.publicar(curso.docente(), desafio).expectStatus().isOk();
		return desafio;
	}

	private RestTestClient.ResponseSpec ajuste(Avisos.Curso curso, String operacion, int monto, UUID alumno) {
		Map<String, Object> pedido = new java.util.HashMap<>();
		pedido.put("grantId", UUID.randomUUID());
		pedido.put("operation", operacion);
		pedido.put("amount", monto);
		// Quitar monedas pide un concepto que valga para eso y un motivo escrito.
		pedido.put("concept", operacion.equals("DEBIT") ? "OTHER" : "CLASS_PARTICIPATION");
		pedido.put("reason", operacion.equals("DEBIT") ? "corrección" : null);
		pedido.put("studentIds", List.of(alumno));
		return Desafios.post(curso.docente(), COINS, pedido, curso.cohorte().id());
	}

	private static CoinsMoved coins(Avisos.Curso curso, String tipo, UUID alumno, UUID actor) {
		return new CoinsMoved(curso.escuela().id(), curso.cohorte().id(), alumno, UUID.randomUUID(), tipo,
				new BigDecimal("50"), new BigDecimal("50"), actor, Instant.now());
	}

	/** Lo que haría quien causó el hecho: publica el evento en su transacción y en su organización. */
	private void publicar(TestOrganization escuela, Object evento) {
		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(status -> events.publishEvent(evento)));
	}
}
