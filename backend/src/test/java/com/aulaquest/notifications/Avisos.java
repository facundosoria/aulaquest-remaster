package com.aulaquest.notifications;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.notifications.application.Inbox;
import com.aulaquest.notifications.application.NotificationDraft;
import com.aulaquest.notifications.domain.rules.NotificationKind;
import com.aulaquest.notifications.domain.rules.NotificationTexts;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.TestOrganization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Lo que repiten los tests de integración de {@code notifications}: sembrar avisos por {@link Inbox}, el único que
 * los escribe, y leerlos de la base. No es un bean: cada test la arma con lo que le inyectaron.
 */
final class Avisos {

	private final Inbox inbox;
	private final JdbcTemplate jdbc;

	Avisos(Inbox inbox, JdbcTemplate jdbc) {
		this.inbox = inbox;
		this.jdbc = jdbc;
	}

	/** Un aviso de desafío publicado para esa cuenta, creado hace {@code age}; devuelve su id. */
	UUID sembrar(TestOrganization organization, UUID recipient, String title, Duration age) {
		UUID reference = UUID.randomUUID();
		NotificationDraft draft = new NotificationDraft(NotificationKind.CHALLENGE_PUBLISHED, recipient, null, reference,
				UUID.randomUUID(), reference, NotificationTexts.challengePublished("Álgebra 2027", title));
		int created = TenantScope.call(organization.id(), () -> inbox.deliver(draft));
		if (created != 1) {
			throw new AssertionError("No se creó el aviso sembrado");
		}
		UUID id = jdbc.queryForObject("select id from notifications_notification where recipient_id = ? "
				+ "and reference_id = ?", UUID.class, recipient, reference);
		jdbc.update("update notifications_notification set created_at = now() - make_interval(secs => ?) where id = ?",
				age.toSeconds(), id);
		return id;
	}

	/** Lo deja leído hace {@code ago}. */
	void leerHace(UUID notification, Duration ago) {
		jdbc.update("update notifications_notification set read_at = now() - make_interval(secs => ?) where id = ?",
				ago.toSeconds(), notification);
	}

	int sinLeer(UUID recipient) {
		return jdbc.queryForObject("select count(*) from notifications_notification where recipient_id = ? "
				+ "and read_at is null", Integer.class, recipient);
	}

	boolean existe(UUID notification) {
		return jdbc.queryForObject("select count(*) from notifications_notification where id = ?", Integer.class,
				notification) == 1;
	}

	/** Los avisos de la cuenta, del más viejo al más nuevo: tipo, título, cuerpo, enlace y el hecho que los causó. */
	List<Map<String, Object>> de(UUID recipient) {
		return jdbc.queryForList("select kind, title, body, link, reference_id, cohort_id from notifications_notification "
				+ "where recipient_id = ? order by created_at, id", recipient);
	}

	int cuantos(UUID recipient) {
		return jdbc.queryForObject("select count(*) from notifications_notification where recipient_id = ?",
				Integer.class, recipient);
	}

	/**
	 * Una cohorte activa con su personal y sus alumnos armados por las API de {@code courses}: dos alumnos
	 * validados, uno pendiente y el docente. {@code nombre} es el nombre visible de la cohorte.
	 */
	static Curso curso(Desafios desafios, TestOrganization escuela, String nombre) {
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		UUID materia = Desafios.id(Desafios.post(docente, Desafios.COURSES + "/course-bases",
				Map.of("name", "Materia " + UUID.randomUUID())).expectStatus().isCreated());
		LocalDate inicio = LocalDate.now(ZoneOffset.UTC).plusDays(2);
		UUID cohorte = Desafios.id(Desafios.post(docente, Desafios.COURSES + "/cohorts", Map.of("courseBaseId", materia,
				"displayName", nombre, "startDate", inicio.toString(), "endDate", inicio.plusMonths(4).toString()))
				.expectStatus().isCreated());
		String codigo = (String) Desafios.body(Desafios.post(docente, Desafios.COURSES + "/cohorts/{id}/activate",
				Map.of(), cohorte).expectStatus().isOk()).get("invitationCode");
		Desafios.Cohorte activa = new Desafios.Cohorte(cohorte, codigo);
		Desafios.Cuenta ana = desafios.cuenta(escuela, Role.STUDENT, "Alvarez");
		Desafios.Cuenta beto = desafios.cuenta(escuela, Role.STUDENT, "Benitez");
		Desafios.Cuenta pendiente = desafios.cuenta(escuela, Role.STUDENT, "Pereyra");
		Desafios.validado(docente, ana.client(), activa, "A-" + UUID.randomUUID().toString().substring(0, 6));
		Desafios.validado(docente, beto.client(), activa, "B-" + UUID.randomUUID().toString().substring(0, 6));
		Desafios.inscribir(pendiente.client(), activa, "P-" + UUID.randomUUID().toString().substring(0, 6));
		return new Curso(escuela, docente, escuela.user(Role.PROFESSOR).id(), activa, nombre, ana, beto, pendiente);
	}

	record Curso(TestOrganization escuela, RestTestClient docente, UUID docenteId, Desafios.Cohorte cohorte,
			String nombre, Desafios.Cuenta ana, Desafios.Cuenta beto, Desafios.Cuenta pendiente) {
	}
}
