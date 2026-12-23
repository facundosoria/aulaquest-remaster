package com.aulaquest.identity;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import com.aulaquest.identity.application.InvitationService;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Reenviar y anular una invitación, y la recuperación de clave de una cuenta pendiente. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class ReenvioIT {

	private static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String PASSWORD = "una clave elegida por mi";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final SentMails mails;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final InvitationService invitations;
	private final Organizations organizationRows;

	@Autowired
	ReenvioIT(RestTestClient http, TestOrganizations organizations, SentMails mails, JdbcTemplate jdbc,
			PlatformTransactionManager transactions, InvitationService invitations, Organizations organizationRows) {
		this.http = http;
		this.organizations = organizations;
		this.mails = mails;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.invitations = invitations;
		this.organizationRows = organizationRows;
	}

	@Test
	void reenviar_manda_un_enlace_nuevo_y_el_anterior_deja_de_servir(CapturedOutput output) {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "reenvio", Role.PROFESSOR);

		resend(escuela.as(Role.GESTOR), invited.id()).expectStatus().isNoContent().expectBody().isEmpty();

		assertThat(mails.countTo(invited.email())).isEqualTo(2);
		String fresh = mails.lastTokenTo(invited.email());
		assertThat(output.getAll()).doesNotContain(invited.token(), fresh);
		assertThat(links(invited.id())).isEqualTo(1);
		expectInvalidLink(activate(invited.token()));
		activate(fresh).expectStatus().isNoContent();
	}

	@Test
	void reenviar_y_anular_solo_valen_sobre_una_pendiente_que_quien_pide_puede_invitar() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		Invitation admin = invite(escuela, "admin", Role.ADMIN);
		UUID active = escuela.user(Role.PROFESSOR).id();

		for (var action : List.<BiFunction<RestTestClient, UUID, RestTestClient.ResponseSpec>>of(
				this::resend, this::cancel)) {
			expectProblem(action.apply(escuela.as(Role.GESTOR), admin.id()), 403, "forbidden");
			// Sin el permiso no se llega ni a saber si la cuenta existe.
			expectProblem(action.apply(escuela.as(Role.PROFESSOR), UUID.randomUUID()), 403, "forbidden");
			expectProblem(action.apply(escuela.as(Role.STUDENT), UUID.randomUUID()), 403, "forbidden");
			expectProblem(action.apply(otra.as(Role.ADMIN), admin.id()), 404, "not-found");
			expectProblem(action.apply(escuela.as(Role.ADMIN), UUID.randomUUID()), 404, "not-found");
			expectProblem(action.apply(escuela.as(Role.ADMIN), active), 409, "conflict");
		}

		assertThat(mails.countTo(admin.email())).isEqualTo(1);
		assertThat(statusOf(admin.id())).isEqualTo("PENDING_EMAIL");
		assertThat(statusOf(active)).isEqualTo("ACTIVE");
		activate(admin.token()).expectStatus().isNoContent();
	}

	/** Los estados salen del enum: uno nuevo queda cubierto sin tocar este test. */
	@ParameterizedTest
	@EnumSource(mode = EnumSource.Mode.EXCLUDE, names = "PENDING_EMAIL")
	void una_cuenta_que_no_esta_pendiente_no_se_reenvia_ni_se_anula_ni_recibe_otra_invitacion(AccountStatus status) {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "ya.no", Role.STUDENT);
		jdbc.update("update identity_account set status = ?, deactivated_at = case when ? then now() end where id = ?",
				status.name(), status == AccountStatus.DEACTIVATED, invited.id());

		expectProblem(resend(escuela.as(Role.ADMIN), invited.id()), 409, "conflict");
		expectProblem(cancel(escuela.as(Role.ADMIN), invited.id()), 409, "conflict");
		// Como si hubiera dejado de estar pendiente entre que "olvidé mi clave" la encontró y la bloqueó.
		TenantScope.run(escuela.id(), () -> invitations.resendToOwner(
				organizationRows.findById(escuela.id()).orElseThrow(), invited.id()));

		assertThat(statusOf(invited.id())).isEqualTo(status.name());
		assertThat(mails.countTo(invited.email())).isEqualTo(1);
		assertThat(links(invited.id())).isEqualTo(1);

		reset(escuela, invited.email()).expectStatus().isNoContent();
		if (status == AccountStatus.DEACTIVATED) {
			assertThat(mails.countTo(invited.email())).isEqualTo(1);
		} else {
			assertThat(mails.lastLinkTo(invited.email())).contains("/reset?token=");
		}
	}

	@Test
	void anular_desactiva_la_cuenta_borra_su_enlace_y_libera_el_correo() {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "anulada", Role.STUDENT);

		cancel(escuela.as(Role.GESTOR), invited.id()).expectStatus().isNoContent().expectBody().isEmpty();

		assertThat(statusOf(invited.id())).isEqualTo("DEACTIVATED");
		assertThat(links(invited.id())).isZero();
		expectInvalidLink(activate(invited.token()));
		escuela.login(invited.email(), PASSWORD).expectStatus().isUnauthorized();
		expectProblem(resend(escuela.as(Role.ADMIN), invited.id()), 409, "conflict");
		assertThat(invite(escuela, "anulada", Role.STUDENT).id()).isNotEqualTo(invited.id());
	}

	@Test
	void reenviar_con_un_dominio_que_dejo_de_estar_permitido_es_400_y_el_intento_cuenta() {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "dominio", Role.PROFESSOR);
		allowDomains(escuela, "otra.test");

		for (int i = 0; i < 3; i++) {
			expectProblem(resend(escuela.as(Role.ADMIN), invited.id()), 400, "validation-error");
		}
		expectProblem(resend(escuela.as(Role.ADMIN), invited.id()), 429, "too-many-attempts");

		assertThat(mails.countTo(invited.email())).isEqualTo(1);
		assertThat(links(invited.id())).isEqualTo(1);
	}

	@Test
	void la_cuarta_vez_en_quince_minutos_es_429_y_al_cumplirse_se_puede_de_nuevo() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		Invitation invited = invite(escuela, "insistente", Role.ADMIN);
		RestTestClient admin = escuela.as(Role.ADMIN);

		// Quien no puede no le gasta el cupo a la cuenta.
		for (int i = 0; i < 3; i++) {
			resend(escuela.as(Role.GESTOR), invited.id()).expectStatus().isForbidden();
			resend(otra.as(Role.ADMIN), invited.id()).expectStatus().isNotFound();
		}
		for (int i = 0; i < 3; i++) {
			resend(admin, invited.id()).expectStatus().isNoContent();
		}
		resend(admin, invited.id()).expectStatus().isEqualTo(429).expectHeader().exists("Retry-After");
		// Es por cuenta.
		resend(admin, invite(escuela, "otra.persona", Role.ADMIN).id()).expectStatus().isNoContent();

		ageWindow(escuela, "14 minutes 50 seconds");
		resend(admin, invited.id()).expectStatus().isEqualTo(429);
		assertThat(mails.countTo(invited.email())).isEqualTo(4);
		ageWindow(escuela, "15 minutes");
		resend(admin, invited.id()).expectStatus().isNoContent();
	}

	@Test
	void olvide_mi_clave_de_una_pendiente_manda_la_invitacion_y_no_se_distingue() {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "olvidadiza", Role.STUDENT);
		// El cupo de quien invita es otro: gastado, la persona igual la puede pedir.
		for (int i = 0; i < 3; i++) {
			resend(escuela.as(Role.ADMIN), invited.id()).expectStatus().isNoContent();
		}
		String previous = mails.lastTokenTo(invited.email());

		for (String email : List.of(invited.email(), "nadie@" + escuela.slug() + ".test")) {
			reset(escuela, email).expectStatus().isNoContent().expectBody().isEmpty();
		}
		assertThat(mails.countTo(invited.email())).isEqualTo(5);
		assertThat(mails.lastLinkTo(invited.email())).contains("/activate?token=");
		String fresh = mails.lastTokenTo(invited.email());
		expectInvalidLink(activate(previous));

		for (String email : List.of(invited.email(), "nadie@" + escuela.slug() + ".test")) {
			reset(escuela, email).expectStatus().isNoContent();
			reset(escuela, email).expectStatus().isNoContent();
			expectProblem(reset(escuela, email), 429, "too-many-attempts");
		}
		assertThat(mails.countTo(invited.email())).isEqualTo(7);
		assertThat(links(invited.id())).isEqualTo(1);
		expectInvalidLink(activate(fresh));
		activate(mails.lastTokenTo(invited.email())).expectStatus().isNoContent();
	}

	@Test
	void olvide_mi_clave_de_una_pendiente_con_el_dominio_fuera_de_la_lista_responde_igual_y_no_manda() {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "fuera", Role.PROFESSOR);
		allowDomains(escuela, "otra.test");

		reset(escuela, invited.email()).expectStatus().isNoContent().expectBody().isEmpty();

		assertThat(mails.countTo(invited.email())).isEqualTo(1);
		assertThat(links(invited.id())).isEqualTo(1);
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void reenviar_contra_activar_queda_activada_o_con_el_enlace_nuevo(boolean resendFirst) throws Exception {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "cruce", Role.PROFESSOR);
		RestTestClient admin = escuela.as(Role.ADMIN);

		List<Integer> statuses = oneAfterTheOther(invited.id(), resendFirst,
				() -> resend(admin, invited.id()), () -> activate(invited.token()));

		if (resendFirst) {
			assertThat(statuses).containsExactly(204, 400);
			assertThat(statusOf(invited.id())).isEqualTo("PENDING_EMAIL");
			assertThat(links(invited.id())).isEqualTo(1);
			activate(mails.lastTokenTo(invited.email())).expectStatus().isNoContent();
		} else {
			assertThat(statuses).containsExactly(409, 204);
			assertThat(statusOf(invited.id())).isEqualTo("ACTIVE");
			assertThat(mails.countTo(invited.email())).isEqualTo(1);
			escuela.login(invited.email(), PASSWORD).expectStatus().isOk();
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void anular_contra_activar_queda_anulada_o_activada(boolean cancelFirst) throws Exception {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "cruce", Role.PROFESSOR);
		RestTestClient admin = escuela.as(Role.ADMIN);

		List<Integer> statuses = oneAfterTheOther(invited.id(), cancelFirst,
				() -> cancel(admin, invited.id()), () -> activate(invited.token()));

		if (cancelFirst) {
			assertThat(statuses).containsExactly(204, 400);
			assertThat(statusOf(invited.id())).isEqualTo("DEACTIVATED");
			escuela.login(invited.email(), PASSWORD).expectStatus().isUnauthorized();
		} else {
			assertThat(statuses).containsExactly(409, 204);
			assertThat(statusOf(invited.id())).isEqualTo("ACTIVE");
			escuela.login(invited.email(), PASSWORD).expectStatus().isOk();
		}
	}

	/** "Olvidé mi clave" la ve pendiente, espera la fila y, al tenerla, ya no lo está. */
	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void olvide_mi_clave_que_llega_detras_de_anular_o_activar_no_manda_nada(boolean cancelled) throws Exception {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "tarde", Role.PROFESSOR);
		RestTestClient admin = escuela.as(Role.ADMIN);

		List<Integer> statuses = oneAfterTheOther(invited.id(), true,
				() -> cancelled ? cancel(admin, invited.id()) : activate(invited.token()),
				() -> reset(escuela, invited.email()));

		assertThat(statuses).containsExactly(204, 204);
		assertThat(statusOf(invited.id())).isEqualTo(cancelled ? "DEACTIVATED" : "ACTIVE");
		assertThat(mails.countTo(invited.email())).isEqualTo(1);
		assertThat(links(invited.id())).isEqualTo(cancelled ? 0 : 1);
	}

	@Test
	void dos_reenvios_a_la_vez_dejan_un_solo_enlace_con_la_hora_de_despues_de_esperar() throws Exception {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "doble", Role.PROFESSOR);
		RestTestClient admin = escuela.as(Role.ADMIN);
		Instant[] released = new Instant[1];

		List<Integer> statuses = atTheSameTime("identity_account", "id", invited.id(), released,
				() -> resend(admin, invited.id()), () -> resend(admin, invited.id()));

		assertThat(statuses).containsExactly(204, 204);
		assertThat(links(invited.id())).isEqualTo(1);
		assertThat(jdbc.queryForObject("select created_at from identity_one_time_token where account_id = ?",
				Timestamp.class, invited.id()).toInstant()).isAfterOrEqualTo(released[0]);
	}

	@Test
	void dos_anulaciones_a_la_vez_anulan_una_sola_con_la_hora_de_despues_de_esperar() throws Exception {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "doble", Role.PROFESSOR);
		RestTestClient admin = escuela.as(Role.ADMIN);
		Instant[] released = new Instant[1];

		List<Integer> statuses = atTheSameTime("identity_account", "id", invited.id(), released,
				() -> cancel(admin, invited.id()), () -> cancel(admin, invited.id()));

		assertThat(statuses).containsExactlyInAnyOrder(204, 409);
		assertThat(jdbc.queryForObject("select deactivated_at from identity_account where id = ?", Timestamp.class,
				invited.id()).toInstant()).isAfterOrEqualTo(released[0]);
	}

	@Test
	void con_un_reenvio_por_gastar_dos_pedidos_a_la_vez_pasa_uno_solo() throws Exception {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "borde", Role.PROFESSOR);
		RestTestClient admin = escuela.as(Role.ADMIN);
		resend(admin, invited.id()).expectStatus().isNoContent();
		resend(admin, invited.id()).expectStatus().isNoContent();

		List<Integer> statuses = atTheSameTime("identity_attempt_counter", "organization_id", escuela.id(),
				new Instant[1], () -> resend(admin, invited.id()), () -> resend(admin, invited.id()));

		assertThat(statuses).containsExactlyInAnyOrder(204, 429);
		assertThat(mails.countTo(invited.email())).isEqualTo(4);
	}

	/** Hoy nada borra cuentas; si pasara mientras se espera la fila, se responde como si no existiera. */
	@ParameterizedTest
	@ValueSource(strings = {"reenviar", "anular", "activar", "olvide"})
	void una_cuenta_borrada_mientras_se_espera_la_fila_no_es_un_500(String request) throws Exception {
		TestOrganization escuela = organizations.create();
		Invitation invited = invite(escuela, "borrada", Role.PROFESSOR);
		RestTestClient admin = escuela.as(Role.ADMIN);
		Map<String, Supplier<RestTestClient.ResponseSpec>> requests = Map.of(
				"reenviar", () -> resend(admin, invited.id()),
				"anular", () -> cancel(admin, invited.id()),
				"activar", () -> activate(invited.token()),
				"olvide", () -> reset(escuela, invited.email()));

		List<Integer> statuses = whileHeld(() -> {
			jdbc.update("delete from identity_one_time_token where account_id = ?", invited.id());
			jdbc.update("delete from identity_account where id = ?", invited.id());
		}, "identity_account", new Instant[1], false, List.of(requests.get(request)));

		assertThat(statuses).containsExactly(Map.of("reenviar", 404, "anular", 404, "activar", 400, "olvide", 204)
				.get(request));
		assertThat(mails.countTo(invited.email())).isEqualTo(1);
	}

	/** Los dos esperan la cuenta, en este orden: el primero la toma antes. Los status vuelven en ese orden. */
	private List<Integer> oneAfterTheOther(UUID account, boolean asGiven, Supplier<RestTestClient.ResponseSpec> one,
			Supplier<RestTestClient.ResponseSpec> other) throws Exception {
		List<Integer> statuses = atTheSameTime("identity_account", "id", account, new Instant[1],
				asGiven ? one : other, asGiven ? other : one);
		return asGiven ? statuses : statuses.reversed();
	}

	private List<Integer> atTheSameTime(String table, String column, UUID value, Instant[] released,
			Supplier<RestTestClient.ResponseSpec> first, Supplier<RestTestClient.ResponseSpec> second) throws Exception {
		return whileHeld(() -> jdbc.queryForList(
				"select id from " + table + " where " + column + " = ? for update", value), table, released,
				table.equals("identity_account"), List.of(first, second));
	}

	/**
	 * Toma filas en una transacción propia, larga los pedidos de a uno esperando que cada uno quede frenado, y suelta.
	 *
	 * @param linksFree si además se comprueba que ninguno tocó un enlace antes de tener la cuenta
	 */
	private List<Integer> whileHeld(Runnable take, String table, Instant[] released, boolean linksFree,
			List<Supplier<RestTestClient.ResponseSpec>> requests) throws Exception {
		ExecutorService threads = Executors.newFixedThreadPool(requests.size() + 1);
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		try {
			Future<?> holder = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				take.run();
				taken.countDown();
				try {
					release.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			List<Future<Integer>> responses = new ArrayList<>();
			for (var request : requests) {
				responses.add(threads.submit(() -> request.get().returnResult(Void.class).getStatus().value()));
				awaitWaiting(table, responses.size());
				if (linksFree) {
					jdbc.queryForList("select id from identity_one_time_token for update nowait");
				}
			}
			released[0] = Instant.now().truncatedTo(ChronoUnit.MICROS);
			release.countDown();
			holder.get(10, TimeUnit.SECONDS);
			List<Integer> statuses = new ArrayList<>();
			for (var response : responses) {
				statuses.add(response.get(20, TimeUnit.SECONDS));
			}
			return statuses;
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	private void awaitWaiting(String table, int requests) throws InterruptedException {
		for (int i = 0; i < 200 && waiting(table) < requests; i++) {
			Thread.sleep(25);
		}
		assertThat(waiting(table)).as("pedidos esperando la fila de " + table).isEqualTo(requests);
	}

	private int waiting(String table) {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike ?", Integer.class, "%" + table + "%");
	}

	private record Invitation(UUID id, String email, String token) { }

	private Invitation invite(TestOrganization organization, String name, Role role) {
		String email = name + "@" + organization.slug() + ".test";
		organization.as(Role.ADMIN).post().uri("/api/v1/accounts/invitations")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Persona", "lastNames", "Invitada", "role", role.name()))
				.exchange().expectStatus().isCreated();
		UUID id = jdbc.queryForObject("select id from identity_account where organization_id = ? and email = ? "
				+ "and deactivated_at is null", UUID.class, organization.id(), email);
		return new Invitation(id, email, mails.lastTokenTo(email));
	}

	private RestTestClient.ResponseSpec resend(RestTestClient as, UUID account) {
		return as.post().uri("/api/v1/accounts/{id}/invitation", account).exchange();
	}

	private RestTestClient.ResponseSpec cancel(RestTestClient as, UUID account) {
		return as.delete().uri("/api/v1/accounts/{id}/invitation", account).exchange();
	}

	private RestTestClient.ResponseSpec activate(String token) {
		return http.post().uri("/api/v1/auth/activation").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", token, "password", PASSWORD)).exchange();
	}

	private RestTestClient.ResponseSpec reset(TestOrganization organization, String email) {
		return http.post().uri("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", organization.slug(), "email", email)).exchange();
	}

	private void allowDomains(TestOrganization organization, String domain) {
		organization.as(Role.ADMIN).put().uri("/api/v1/administration/parameters/PAR-26")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("value", List.of(domain)))
				.exchange().expectStatus().isOk();
	}

	/** Como si las ventanas de reenvío de la organización hubieran empezado hace tanto. */
	private void ageWindow(TestOrganization organization, String age) {
		jdbc.update("update identity_attempt_counter set window_started_at = now() - cast(? as interval) "
				+ "where organization_id = ? and bucket = 'INVITATION_RESEND'", age, organization.id());
	}

	private int links(UUID account) {
		return jdbc.queryForObject("select count(*) from identity_one_time_token where account_id = ?", Integer.class,
				account);
	}

	private String statusOf(UUID account) {
		return jdbc.queryForObject("select status from identity_account where id = ?", String.class, account);
	}

	private static void expectInvalidLink(RestTestClient.ResponseSpec response) {
		expectProblem(response, 400, "invalid-link");
	}

	private static void expectProblem(RestTestClient.ResponseSpec response, int status, String type) {
		response.expectStatus().isEqualTo(status).expectBody().jsonPath("$.type").isEqualTo(PROBLEM + type);
	}
}
