package com.aulaquest.notifications;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.challenges.spi.event.ChallengePublished;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.notifications.application.Inbox;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Criterio 21: dos organizaciones; la campana de una no ve la de la otra y el oyente escribe en la del evento. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class AislamientoCampanaIT {

	private static final String BASE = "/api/v1/notifications";

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final Avisos avisos;
	private final JdbcTemplate jdbc;
	private final AvisosIT.Directorio directorio;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;

	@Autowired
	AislamientoCampanaIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, Inbox inbox,
			JdbcTemplate jdbc, AvisosIT.Directorio directorio, ApplicationEventPublisher events,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.avisos = new Avisos(inbox, jdbc);
		this.jdbc = jdbc;
		this.directorio = directorio;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void una_cuenta_no_ve_los_avisos_de_la_otra_organizacion_y_el_oyente_escribe_en_la_del_evento() {
		TestOrganization norte = organizations.create();
		TestOrganization sur = organizations.create();
		Avisos.Curso cursoNorte = Avisos.curso(desafios, norte, "Álgebra Norte");
		Avisos.Curso cursoSur = Avisos.curso(desafios, sur, "Álgebra Sur");
		UUID desafioNorte = publicar(norte, cursoNorte, "Matrices del norte");
		UUID desafioSur = publicar(sur, cursoSur, "Matrices del sur");

		// El oyente escribió cada aviso en la organización de su evento.
		assertThat(jdbc.queryForList("select distinct organization_id from notifications_notification "
				+ "where reference_id = ?", UUID.class, desafioNorte)).containsExactly(norte.id());
		assertThat(jdbc.queryForList("select distinct organization_id from notifications_notification "
				+ "where reference_id = ?", UUID.class, desafioSur)).containsExactly(sur.id());

		// Cada alumno ve solo la campana de su organización.
		cursoNorte.ana().client().get().uri(BASE).exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.totalItems").isEqualTo(1)
				.jsonPath("$.items[0].title").isEqualTo("Nuevo desafío en Álgebra Norte: Matrices del norte");
		cursoSur.ana().client().get().uri(BASE).exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.totalItems").isEqualTo(1)
				.jsonPath("$.items[0].title").isEqualTo("Nuevo desafío en Álgebra Sur: Matrices del sur");
		// Las cuentas del sur que no son de la cohorte del norte no ven nada de él, con el mismo email de prueba que
		// las del norte.
		for (Role rol : Role.values()) {
			sur.as(rol).get().uri(BASE + "/unread-count").exchange().expectStatus().isOk().expectBody()
					.jsonPath("$.count").isEqualTo(0);
		}
		// Marcar todos en el sur no toca los del norte.
		cursoSur.ana().client().post().uri(BASE + "/read-all").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.updated").isEqualTo(1);
		assertThat(avisos.sinLeer(cursoNorte.ana().id())).isEqualTo(1);
		cursoNorte.ana().client().get().uri(BASE + "/unread-count").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.count").isEqualTo(1);

		// Con el id del aviso de la otra organización en la ruta, 404 y sigue sin leer.
		UUID delNorte = jdbc.queryForObject("select id from notifications_notification where reference_id = ? "
				+ "and recipient_id = ?", UUID.class, desafioNorte, cursoNorte.ana().id());
		sur.as(Role.STUDENT).post().uri(BASE + "/{id}/read", delNorte).exchange().expectStatus().isNotFound();
		cursoSur.ana().client().post().uri(BASE + "/{id}/read", delNorte).exchange().expectStatus().isNotFound();
		assertThat(avisos.sinLeer(cursoNorte.ana().id())).isEqualTo(1);
	}

	/**
	 * El oyente trabaja en la organización del evento y en ninguna otra: un evento del sur, publicado desde un hilo
	 * del norte, no deja avisos en el norte (ni en el sur: la transacción del norte no puede cambiar de organización).
	 */
	@Test
	void un_evento_de_otra_organizacion_no_deja_avisos_en_la_del_hilo(CapturedOutput output) {
		TestOrganization norte = organizations.create();
		TestOrganization sur = organizations.create();
		Avisos.Curso cursoNorte = Avisos.curso(desafios, norte, "Álgebra Norte");
		UUID desafio = UUID.randomUUID();
		directorio.devolver(new ChallengeSummary(desafio, cursoNorte.cohorte().id(), ChallengeKind.THEORETICAL,
				ChallengeStatus.PUBLISHED, "Matrices", true, null));

		TenantScope.run(norte.id(), () -> transaction.executeWithoutResult(status -> events.publishEvent(
				new ChallengePublished(sur.id(), cursoNorte.cohorte().id(), desafio, ChallengeKind.THEORETICAL, true,
						Instant.now()))));

		assertThat(jdbc.queryForObject("select count(*) from notifications_notification where reference_id = ?",
				Integer.class, desafio)).isZero();
		assertThat(output).contains("notifications no pudo avisar por ChallengePublished challenge=" + desafio);
	}

	private UUID publicar(TestOrganization escuela, Avisos.Curso curso, String titulo) {
		UUID desafio = UUID.randomUUID();
		directorio.devolver(new ChallengeSummary(desafio, curso.cohorte().id(), ChallengeKind.THEORETICAL,
				ChallengeStatus.PUBLISHED, titulo, true, null));
		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(status -> events.publishEvent(
				new ChallengePublished(escuela.id(), curso.cohorte().id(), desafio, ChallengeKind.THEORETICAL, true,
						Instant.now()))));
		return desafio;
	}
}
