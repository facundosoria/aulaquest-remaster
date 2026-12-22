package com.aulaquest.notifications;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.notifications.application.Inbox;
import com.aulaquest.notifications.application.NotificationRetention;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

import static org.assertj.core.api.Assertions.assertThat;

/** Criterio 5: la retención de la campana. */
@IntegrationTest
class RetencionCampanaIT {

	private final TestOrganizations organizations;
	private final Avisos avisos;
	private final NotificationRetention retention;
	private final Clock clock;
	private final ObjectProvider<ScheduledTaskHolder> schedulers;

	@Autowired
	RetencionCampanaIT(TestOrganizations organizations, Inbox inbox, JdbcTemplate jdbc,
			NotificationRetention retention, Clock clock, ObjectProvider<ScheduledTaskHolder> schedulers) {
		this.organizations = organizations;
		this.avisos = new Avisos(inbox, jdbc);
		this.retention = retention;
		this.clock = clock;
		this.schedulers = schedulers;
	}

	@Test
	void la_tarea_borra_los_leidos_de_mas_de_90_dias_y_nada_mas() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		UUID alumno = escuela.user(Role.STUDENT).id();
		UUID leido91 = avisos.sembrar(escuela, alumno, "Leído hace 91 días", Duration.ofDays(100));
		UUID leido89 = avisos.sembrar(escuela, alumno, "Leído hace 89 días", Duration.ofDays(100));
		UUID sinLeer = avisos.sembrar(escuela, alumno, "Sin leer de hace 200 días", Duration.ofDays(200));
		UUID deOtraOrganizacion = avisos.sembrar(otra, otra.user(Role.STUDENT).id(), "Leído hace 91 días",
				Duration.ofDays(100));
		avisos.leerHace(leido91, Duration.ofDays(91));
		avisos.leerHace(leido89, Duration.ofDays(89));
		avisos.leerHace(deOtraOrganizacion, Duration.ofDays(91));

		int deleted = retention.purge(clock.instant());

		assertThat(deleted).isGreaterThanOrEqualTo(2);
		assertThat(avisos.existe(leido91)).isFalse();
		assertThat(avisos.existe(leido89)).isTrue();
		assertThat(avisos.existe(sinLeer)).isTrue();
		assertThat(avisos.existe(deOtraOrganizacion)).as("la de otra organización, también vencida, se borra en la suya")
				.isFalse();
	}

	/** Si nadie la programa, la tarea existe pero no corre nunca y los leídos se acumulan para siempre. */
	@Test
	void la_tarea_queda_programada_todos_los_dias_a_las_4() {
		assertThat(schedulers.stream().flatMap(holder -> holder.getScheduledTasks().stream()))
				.anySatisfy(scheduled -> {
					assertThat(scheduled.getTask()).isInstanceOf(CronTask.class);
					assertThat(((CronTask) scheduled.getTask()).getExpression()).isEqualTo("0 0 4 * * *");
					assertThat(scheduled.toString()).contains("NotificationRetentionJob.purge");
				});
	}
}
