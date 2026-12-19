package com.aulaquest.identity;

import java.time.Clock;
import java.util.Map;

import com.aulaquest.identity.application.IdentityHousekeeping;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.testsupport.TestSession.ACCESS_COOKIE;
import static org.assertj.core.api.Assertions.assertThat;

/** Lo que en el sistema viejo vencía solo en Redis, acá lo borra una tarea diaria. */
@IntegrationTest
class PurgaIT {

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final IdentityHousekeeping housekeeping;
	private final Clock clock;
	private final JdbcTemplate jdbc;
	private final ObjectProvider<ScheduledTaskHolder> schedulers;

	@Autowired
	PurgaIT(RestTestClient http, TestOrganizations organizations, IdentityHousekeeping housekeeping, Clock clock,
			JdbcTemplate jdbc, ObjectProvider<ScheduledTaskHolder> schedulers) {
		this.http = http;
		this.organizations = organizations;
		this.housekeeping = housekeeping;
		this.clock = clock;
		this.jdbc = jdbc;
		this.schedulers = schedulers;
	}

	/** Si nadie la programa, la purga existe pero no corre nunca y las tablas crecen para siempre. */
	@Test
	void la_purga_queda_programada_todos_los_dias_a_las_tres_y_media() {
		assertThat(schedulers.stream().flatMap(holder -> holder.getScheduledTasks().stream()))
				.anySatisfy(scheduled -> {
					assertThat(scheduled.getTask()).isInstanceOf(CronTask.class);
					assertThat(((CronTask) scheduled.getTask()).getExpression()).isEqualTo("0 30 3 * * *");
					assertThat(scheduled.toString()).contains("IdentityHousekeepingJob.purge");
				});
	}

	@Test
	void la_purga_borra_lo_vencido_y_deja_lo_que_sigue_vigente() {
		TestOrganization vencida = organizations.create();
		TestOrganization vigente = organizations.create();
		leaveOneOfEach(vencida);
		TestSession sesionVigente = leaveOneOfEach(vigente);
		assertThat(rowsOf(vencida)).isEqualTo(rowsOf(vigente)).isEqualTo(new Rows(1, 1, 1, 4));

		jdbc.update("update identity_session set expires_at = now() - interval '1 second' where organization_id = ?",
				vencida.id());
		jdbc.update("update identity_login_challenge set expires_at = now() - interval '1 second' "
				+ "where organization_id = ?", vencida.id());
		jdbc.update("update identity_one_time_token set expires_at = now() - interval '1 second' "
				+ "where organization_id = ?", vencida.id());
		jdbc.update("update identity_attempt_counter set updated_at = now() - interval '25 hours' "
				+ "where organization_id = ?", vencida.id());

		housekeeping.purge(clock.instant());

		assertThat(rowsOf(vencida)).isEqualTo(new Rows(0, 0, 0, 0));
		assertThat(rowsOf(vigente)).isEqualTo(new Rows(1, 1, 1, 4));
		http.get().uri("/api/v1/auth/me").cookie(ACCESS_COOKIE, sesionVigente.accessToken())
				.exchange().expectStatus().isOk();
	}

	/**
	 * Deja una sesión, un desafío, un enlace y cuatro contadores (el de entrar de cada usuario, el
	 * de códigos y el de recuperar).
	 *
	 * @return la sesión
	 */
	private TestSession leaveOneOfEach(TestOrganization organization) {
		TestSession session = organization.signIn(Role.GESTOR);

		jdbc.update("update identity_organization set email_second_factor = true where id = ?", organization.id());
		TestUser alumno = organization.user(Role.STUDENT);
		organization.login(alumno.email(), alumno.password()).expectStatus().isAccepted();
		http.post().uri("/api/v1/auth/password/reset")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", organization.slug(), "email", alumno.email()))
				.exchange()
				.expectStatus().isNoContent();
		return session;
	}

	private Rows rowsOf(TestOrganization organization) {
		return new Rows(count("identity_session", organization), count("identity_login_challenge", organization),
				count("identity_one_time_token", organization), count("identity_attempt_counter", organization));
	}

	private int count(String table, TestOrganization organization) {
		return jdbc.queryForObject("select count(*) from " + table + " where organization_id = ?", Integer.class,
				organization.id());
	}

	private record Rows(int sessions, int challenges, int tokens, int counters) {
	}
}
