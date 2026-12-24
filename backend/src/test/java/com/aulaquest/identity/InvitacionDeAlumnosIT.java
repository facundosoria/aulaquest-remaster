package com.aulaquest.identity;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.spi.StudentInvitations;
import com.aulaquest.identity.spi.StudentInvitations.Result;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@link StudentInvitations}: la invitación de alumnos que usan otros módulos. */
@IntegrationTest
class InvitacionDeAlumnosIT {

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final StudentInvitations invitations;
	private final SentMails mails;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	InvitacionDeAlumnosIT(RestTestClient http, TestOrganizations organizations, StudentInvitations invitations,
			SentMails mails, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.http = http;
		this.organizations = organizations;
		this.invitations = invitations;
		this.mails = mails;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void un_correo_sin_cuenta_crea_un_alumno_pendiente_con_un_enlace_que_sirve() {
		TestOrganization escuela = organizations.create();
		String email = emailDe(escuela, "nueva");

		assertThat(invite(escuela, "  " + email.toUpperCase() + " ")).isEqualTo(Result.INVITED);

		assertThat(accounts(escuela, email)).containsExactly("STUDENT PENDING_EMAIL");
		assertThat(mails.countTo(email)).isEqualTo(1);
		activate(mails.lastTokenTo(email)).expectStatus().isNoContent();
		assertThat(accounts(escuela, email)).containsExactly("STUDENT PENDING_COURSE");
		assertThat(invite(escuela, email)).isEqualTo(Result.ALREADY_ACTIVE);
		assertThat(mails.countTo(email)).isEqualTo(1);
	}

	@Test
	void a_una_pendiente_le_cambia_el_enlace_hasta_tres_veces_cada_15_minutos() {
		TestOrganization escuela = organizations.create();
		String email = emailDe(escuela, "pendiente");
		invite(escuela, email);
		String first = mails.lastTokenTo(email);

		assertThat(invite(escuela, email)).isEqualTo(Result.INVITED);
		activate(first).expectStatus().isBadRequest();
		assertThat(links(escuela, email)).isEqualTo(1);
		assertThat(mails.countTo(email)).isEqualTo(2);

		invite(escuela, email);
		invite(escuela, email);
		assertThat(invite(escuela, email)).isEqualTo(Result.INVITED);
		assertThat(mails.countTo(email)).isEqualTo(4);
		// Es el mismo cupo que el reenvío a mano.
		escuela.as(Role.ADMIN).post().uri("/api/v1/accounts/{id}/invitation", accountId(escuela, email)).exchange()
				.expectStatus().isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
		activate(mails.lastTokenTo(email)).expectStatus().isNoContent();
	}

	@Test
	void cada_cuenta_que_ya_existe_tiene_su_respuesta_y_ninguna_recibe_correo() {
		TestOrganization escuela = organizations.create();
		TestUser student = escuela.user(Role.STUDENT);
		assertThat(invite(escuela, student.email())).isEqualTo(Result.ALREADY_ACTIVE);
		for (Role role : List.of(Role.ADMIN, Role.GESTOR, Role.PROFESSOR)) {
			assertThat(invite(escuela, escuela.user(role).email())).isEqualTo(Result.NOT_A_STUDENT);
		}
		String professor = emailDe(escuela, "docente.pendiente");
		inviteByHand(escuela, professor, "PROFESSOR");
		assertThat(invite(escuela, professor)).isEqualTo(Result.NOT_A_STUDENT);
		assertThat(mails.countTo(professor)).isEqualTo(1);

		escuela.as(Role.ADMIN).post().uri("/api/v1/accounts/{id}/suspension", student.id()).exchange()
				.expectStatus().isNoContent();
		assertThat(invite(escuela, student.email())).isEqualTo(Result.BLOCKED);
		assertThat(accounts(escuela, student.email())).containsExactly("STUDENT SUSPENDED");
		assertThat(links(escuela, student.email())).isZero();
	}

	@Test
	void una_baja_no_vuelve_y_una_invitacion_anulada_si() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		TestUser student = escuela.user(Role.STUDENT);
		deactivate(escuela, student);

		int before = mails.countTo(student.email());
		assertThat(invite(escuela, student.email())).isEqualTo(Result.BLOCKED);
		assertThat(accounts(escuela, student.email())).containsExactly("STUDENT DEACTIVATED");
		assertThat(mails.countTo(student.email())).isEqualTo(before);
		// La baja es de una organización: en otra, ese correo es otra persona.
		assertThat(invite(otra, emailDe(escuela, "otra"))).isEqualTo(Result.INVITED);
		assertThat(accounts(escuela, emailDe(escuela, "otra"))).isEmpty();
		assertThat(invite(otra, student.email())).isEqualTo(Result.ALREADY_ACTIVE);

		String cancelled = emailDe(escuela, "anulada");
		invite(escuela, cancelled);
		cancel(escuela, cancelled);
		assertThat(invite(escuela, cancelled)).isEqualTo(Result.INVITED);
		assertThat(accounts(escuela, cancelled)).containsExactlyInAnyOrder("STUDENT DEACTIVATED",
				"STUDENT PENDING_EMAIL");

		// Si quien puede la volvió a invitar, vale la cuenta nueva; anulada esa, sigue la baja de antes.
		inviteByHand(escuela, student.email(), "STUDENT");
		assertThat(invite(escuela, student.email())).isEqualTo(Result.INVITED);
		cancel(escuela, student.email());
		assertThat(invite(escuela, student.email())).isEqualTo(Result.BLOCKED);
	}

	@Test
	void no_invita_con_datos_invalidos_sin_transaccion_ni_en_una_organizacion_suspendida() {
		TestOrganization escuela = organizations.create();
		escuela.as(Role.ADMIN).put().uri("/api/v1/administration/parameters/PAR-26")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("value", List.of("example.com")))
				.exchange().expectStatus().isOk();
		String foreign = "alumna@" + escuela.slug() + ".test";

		assertThat(TenantScope.call(escuela.id(), () -> invitations.problemsWith(foreign, "Juan (h)", "Paz")))
				.containsExactly(new StudentInvitations.Problem("email", "domain_not_allowed"),
						new StudentInvitations.Problem("first_names", "invalid_name"));
		// No dice nada de las cuentas: una que existe contesta como una que no.
		String taken = emailDe(escuela, "ocupada");
		invite(escuela, taken);
		assertThat(TenantScope.call(escuela.id(), () -> invitations.problemsWith(taken, "Ana", "Paz"))).isEmpty();
		assertThat(invite(escuela, foreign)).isEqualTo(Result.INVALID);
		assertThat(accounts(escuela, foreign)).isEmpty();

		String email = emailDe(escuela, "sin.transaccion");
		assertThatThrownBy(() -> TenantScope.call(escuela.id(), () -> invitations.invite(email, "Ana", "Paz")))
				.isInstanceOf(IllegalTransactionStateException.class);
		assertThatThrownBy(() -> transaction.execute(tx -> invitations.invite(email, "Ana", "Paz")))
				.isInstanceOf(IllegalStateException.class);
		jdbc.update("update identity_organization set status = 'SUSPENDED' where id = ?", escuela.id());
		assertThat(invite(escuela, email)).isEqualTo(Result.BLOCKED);
		assertThat(accounts(escuela, email)).isEmpty();
		assertThat(mails.countTo(email)).isZero();
	}

	/** La segunda espera a la primera y ve su cuenta: ninguna de las dos falla. */
	@Test
	void dos_invitaciones_a_la_vez_dejan_una_cuenta_y_un_solo_enlace() throws Exception {
		TestOrganization escuela = organizations.create();
		String email = emailDe(escuela, "a.la.vez");

		List<Result> results = whileHolding(escuela, () -> invitations.invite(email, "Ana", "Paz"),
				() -> invite(escuela, email));

		assertThat(results).containsExactly(Result.INVITED, Result.INVITED);
		assertThat(accounts(escuela, email)).containsExactly("STUDENT PENDING_EMAIL");
		assertThat(links(escuela, email)).isEqualTo(1);
	}

	/**
	 * El contador sin confirmar es el del primer reenvío a mano que llega a la vez: el que anota {@code invite} choca
	 * con él.
	 */
	@Test
	void un_primer_reenvio_a_la_vez_hace_fallar_invite_y_alcanza_con_volver_a_llamar() throws Exception {
		TestOrganization escuela = organizations.create();
		String email = emailDe(escuela, "contador");
		invite(escuela, email);
		// Para saber con qué clave se anota: un reenvío deja el contador, que se saca y vuelve sin confirmar.
		escuela.as(Role.ADMIN).post().uri("/api/v1/accounts/{id}/invitation", accountId(escuela, email)).exchange()
				.expectStatus().isNoContent();
		Map<String, Object> counter = jdbc.queryForMap("select id, key_hash from identity_attempt_counter "
				+ "where organization_id = ? and bucket = 'INVITATION_RESEND'", escuela.id());
		jdbc.update("delete from identity_attempt_counter where id = ?", counter.get("id"));
		int before = mails.countTo(email);

		assertThatThrownBy(() -> whileHolding(escuela, () -> {
			jdbc.update("""
					insert into identity_attempt_counter (id, version, organization_id, bucket, key_hash,
					window_started_at, attempts, strikes, updated_at)
					values (?, 0, ?, 'INVITATION_RESEND', ?, now(), 1, 0, now())""",
					counter.get("id"), escuela.id(), counter.get("key_hash"));
			return Result.INVITED;
		}, () -> invite(escuela, email))).hasCauseInstanceOf(DataIntegrityViolationException.class);

		assertThat(mails.countTo(email)).isEqualTo(before);
		assertThat(links(escuela, email)).isEqualTo(1);
		assertThat(invite(escuela, email)).isEqualTo(Result.INVITED);
		assertThat(mails.countTo(email)).isEqualTo(before + 1);
		assertThat(links(escuela, email)).isEqualTo(1);
	}

	@Test
	void una_baja_que_se_confirma_mientras_espera_la_deja_afuera() throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser student = escuela.user(Role.STUDENT);
		int before = mails.countTo(student.email());

		List<Result> results = whileHolding(escuela, () -> {
			jdbc.update("update identity_account set status = 'DEACTIVATED', deactivated_at = now(), "
					+ "version = version + 1 where id = ?", student.id());
			jdbc.update("""
					insert into identity_account_change (id, organization_id, actor_id, account_id, action,
					previous_value, new_value, created_at)
					values (gen_random_uuid(), ?, ?, ?, 'DEACTIVATED', 'ACTIVE', 'DEACTIVATED', now())""",
					escuela.id(), escuela.user(Role.ADMIN).id(), student.id());
			return Result.BLOCKED;
		}, () -> invite(escuela, student.email()));

		assertThat(results).containsExactly(Result.BLOCKED, Result.BLOCKED);
		assertThat(mails.countTo(student.email())).isEqualTo(before);
	}

	/** Corre {@code first} sin confirmar, larga {@code second} y confirma cuando la ve esperando una fila. */
	private List<Result> whileHolding(TestOrganization organization, java.util.function.Supplier<Result> first,
			java.util.function.Supplier<Result> second) throws Exception {
		CountDownLatch done = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			Future<Result> holder = threads.submit(() -> TenantScope.call(organization.id(),
					() -> transaction.execute(tx -> {
						Result result = first.get();
						done.countDown();
						try {
							release.await(20, TimeUnit.SECONDS);
						} catch (InterruptedException e) {
							Thread.currentThread().interrupt();
						}
						return result;
					})));
			assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
			Future<Result> waiter = threads.submit(second::get);
			for (int i = 0; i < 200 && blocked() == 0 && !waiter.isDone(); i++) {
				Thread.sleep(25);
			}
			assertThat(blocked()).as("la segunda espera a la primera").isPositive();
			release.countDown();
			return List.of(holder.get(10, TimeUnit.SECONDS), waiter.get(20, TimeUnit.SECONDS));
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	private int blocked() {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike '%identity_%'", Integer.class);
	}

	private Result invite(TestOrganization organization, String email) {
		return TenantScope.call(organization.id(),
				() -> transaction.execute(tx -> invitations.invite(email, "Ana", "Paz")));
	}

	private static String emailDe(TestOrganization organization, String name) {
		return name + "." + organization.slug() + "@example.com";
	}

	private RestTestClient.ResponseSpec activate(String token) {
		return http.post().uri("/api/v1/auth/activation")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", token, "password", "una clave nueva y larga"))
				.exchange();
	}

	private static void inviteByHand(TestOrganization organization, String email, String role) {
		organization.as(Role.ADMIN).post().uri("/api/v1/accounts/invitations")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Persona", "lastNames", "Invitada", "role", role))
				.exchange().expectStatus().isCreated();
	}

	private void cancel(TestOrganization organization, String email) {
		organization.as(Role.ADMIN).delete().uri("/api/v1/accounts/{id}/invitation", accountId(organization, email))
				.exchange().expectStatus().isNoContent();
	}

	private static void deactivate(TestOrganization organization, TestUser user) {
		organization.as(Role.ADMIN).post().uri("/api/v1/accounts/{id}/deactivation", user.id())
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("currentPassword", organization.user(Role.ADMIN).password(), "email", user.email()))
				.exchange().expectStatus().isNoContent();
	}

	/** La cuenta viva con ese correo. */
	private UUID accountId(TestOrganization organization, String email) {
		return jdbc.queryForObject("select id from identity_account where organization_id = ? and email = ? "
				+ "and deactivated_at is null", UUID.class, organization.id(), email);
	}

	private List<String> accounts(TestOrganization organization, String email) {
		return jdbc.queryForList("select role || ' ' || status from identity_account where organization_id = ? "
				+ "and email = ?", String.class, organization.id(), email);
	}

	private int links(TestOrganization organization, String email) {
		return jdbc.queryForObject("select count(*) from identity_one_time_token t join identity_account a "
				+ "on a.id = t.account_id where a.organization_id = ? and a.email = ? and t.purpose = 'ACTIVATION'",
				Integer.class, organization.id(), email);
	}
}
