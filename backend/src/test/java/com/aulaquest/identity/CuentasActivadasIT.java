package com.aulaquest.identity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@link AccountDirectory#activatedStudents}: cuáles de esos correos son de un alumno que ya activó. */
@IntegrationTest
class CuentasActivadasIT {

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AccountDirectory directory;
	private final SentMails mails;
	private final JdbcTemplate jdbc;

	@Autowired
	CuentasActivadasIT(RestTestClient http, TestOrganizations organizations, AccountDirectory directory,
			SentMails mails, JdbcTemplate jdbc) {
		this.http = http;
		this.organizations = organizations;
		this.directory = directory;
		this.mails = mails;
		this.jdbc = jdbc;
	}

	@Test
	void solo_los_alumnos_que_activaron_y_los_demas_se_ven_iguales() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		String active = escuela.user(Role.STUDENT).email();
		String waiting = invite(escuela, "sin.curso", "STUDENT");
		activate(waiting);
		String suspended = invite(escuela, "suspendida", "STUDENT");
		activate(suspended);
		jdbc.update("update identity_account set status = 'SUSPENDED' where email = ?", suspended);
		String pending = invite(escuela, "pendiente", "STUDENT");
		String gone = invite(escuela, "baja", "STUDENT");
		activate(gone);
		escuela.as(Role.ADMIN).post().uri("/api/v1/accounts/{id}/deactivation", accountId(gone))
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("currentPassword", escuela.user(Role.ADMIN).password(), "email", gone))
				.exchange().expectStatus().isNoContent();
		String teacher = invite(escuela, "docente", "PROFESSOR");
		activate(teacher);
		String foreign = invite(otra, "ajena", "STUDENT");
		activate(foreign);

		List<String> asked = new ArrayList<>(Arrays.asList(active, "\u2003" + waiting.toUpperCase() + " ", suspended,
				pending, gone, teacher, escuela.user(Role.ADMIN).email(), escuela.user(Role.GESTOR).email(),
				escuela.user(Role.PROFESSOR).email(), foreign, "nadie@example.com", null));

		assertThat(activated(escuela, asked)).containsExactlyInAnyOrder(active, "\u2003" + waiting.toUpperCase() + " ",
				suspended);
		assertThat(activated(otra, List.of(waiting, foreign))).containsExactly(foreign);
	}

	@Test
	void se_preguntan_hasta_350_y_siempre_dentro_de_una_organizacion() {
		TestOrganization escuela = organizations.create();
		TestUser student = escuela.user(Role.STUDENT);
		List<String> many = new ArrayList<>(IntStream.range(0, 349).mapToObj(n -> "n" + n + "@example.com").toList());
		many.add(student.email());

		assertThat(activated(escuela, many)).containsExactly(student.email());
		assertThat(activated(escuela, List.of())).isEmpty();
		many.add("una.mas@example.com");
		assertThatThrownBy(() -> activated(escuela, many)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> directory.activatedStudents(List.of(student.email())))
				.isInstanceOf(IllegalStateException.class);
	}

	private Set<String> activated(TestOrganization organization, List<String> emails) {
		return TenantScope.call(organization.id(), () -> directory.activatedStudents(emails));
	}

	private static String invite(TestOrganization organization, String name, String role) {
		String email = name + "." + organization.slug() + "@example.com";
		organization.as(Role.ADMIN).post().uri("/api/v1/accounts/invitations")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Persona", "lastNames", "Invitada", "role", role))
				.exchange().expectStatus().isCreated();
		return email;
	}

	private void activate(String email) {
		http.post().uri("/api/v1/auth/activation")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", mails.lastTokenTo(email), "password", "una clave nueva y larga"))
				.exchange().expectStatus().isNoContent();
	}

	private UUID accountId(String email) {
		return jdbc.queryForObject("select id from identity_account where email = ?", UUID.class, email);
	}
}
