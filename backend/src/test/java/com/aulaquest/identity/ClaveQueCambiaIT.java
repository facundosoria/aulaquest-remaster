package com.aulaquest.identity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.aulaquest.identity.application.AdminRecoveryService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Quien escribió la clave anterior no entra si la clave cambió mientras tanto. La fila de la cuenta se tiene tomada
 * para que el cambio quede primero en la cola y el otro pedido, que ya comparó la clave, detrás.
 */
@IntegrationTest
class ClaveQueCambiaIT {

	private static final String PASSWORD = "una clave elegida por mi";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final AdminRecoveryService recovery;
	private final SentMails mails;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	ClaveQueCambiaIT(RestTestClient http, TestOrganizations organizations, AdminRecoveryService recovery,
			SentMails mails, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.http = http;
		this.organizations = organizations;
		this.recovery = recovery;
		this.mails = mails;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@ParameterizedTest
	@CsvSource({ "recuperacion, entrar", "recuperacion, crear-desafio", "recuperacion, completar-desafio",
			"recuperacion, cambiar-clave",
			"cambio-con-sesion, entrar", "enlace-de-clave, entrar" })
	void un_intento_con_la_clave_anterior_que_se_cruza_con_el_cambio_no_entra(String change, String moment)
			throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser admin = uniqueEmail(escuela, escuela.user(Role.ADMIN));
		Supplier<Integer> changer = changer(change, escuela, admin);
		if (moment.endsWith("desafio")) {
			requireSecondFactor(escuela);
		}
		Supplier<Reply> intruder;
		if (moment.equals("completar-desafio")) {
			String challenge = challenge(escuela, admin);
			String code = mails.lastCodeTo(admin.email());
			intruder = () -> reply(verification(challenge, code));
		} else if (moment.equals("cambiar-clave")) {
			// El intruso ya estaba adentro y quiere dejar su propia clave.
			TestSession session = TestOrganization.sessionIn(escuela.login(admin.email(), admin.password())
					.expectStatus().isOk().returnResult(Void.class));
			intruder = () -> reply(http.post().uri("/api/v1/auth/password/change")
					.cookie(TestSession.ACCESS_COOKIE, session.accessToken()).contentType(MediaType.APPLICATION_JSON)
					.body(Map.of("currentPassword", admin.password(), "newPassword", "la clave del intruso")).exchange());
		} else {
			intruder = () -> reply(escuela.login(admin.email(), admin.password()));
		}

		List<Object> results = whileHolding(() -> lockRow(admin), List.of(changer::get, intruder::get));

		assertThat(results).containsExactly(204, new Reply(401, "urn:aulaquest:problem:invalid-credentials"));
		assertThat(openSessions(admin.id())).isZero();
		if (moment.equals("crear-desafio")) {
			assertThat(challenges(admin.id())).isZero();
		}
		if (moment.equals("cambiar-clave")) {
			escuela.login(admin.email(), PASSWORD).expectStatus().isOk();
		}
	}

	/**
	 * El cambio queda frenado justo después de cerrar las sesiones y antes de confirmar. Sin la cuenta tomada, un
	 * login entra en ese hueco con la clave anterior y su sesión queda.
	 */
	@ParameterizedTest
	@CsvSource({ "cambio-con-sesion", "enlace-de-clave" })
	void un_login_entre_cerrar_las_sesiones_y_confirmar_el_cambio_no_deja_sesion(String change) throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser docente = uniqueEmail(escuela, escuela.user(Role.PROFESSOR));
		Supplier<Integer> changer = changer(change, escuela, docente);
		escuela.login(docente.email(), docente.password()).expectStatus().isOk();
		String pause = "pausa_" + docente.id().toString().replace("-", "");
		jdbc.execute("create function " + pause + "() returns trigger language plpgsql as "
				+ "$$ begin perform pg_advisory_xact_lock(hashtext(new.account_id::text)); return new; end $$");
		try {
			jdbc.execute("create trigger " + pause + " after update on identity_session for each row "
					+ "when (new.account_id = '" + docente.id() + "') execute function " + pause + "()");

			List<Object> results = whileHolding(
					() -> jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))", docente.id().toString()),
					List.of(changer::get, () -> reply(escuela.login(docente.email(), docente.password()))));

			assertThat(results).containsExactly(204,
					new Reply(401, "urn:aulaquest:problem:invalid-credentials"));
			assertThat(openSessions(docente.id())).isZero();
		} finally {
			jdbc.execute("drop function " + pause + "() cascade");
		}
	}

	@Test
	void un_desafio_de_antes_de_cambiar_la_clave_no_abre_sesion() {
		TestOrganization escuela = organizations.create();
		TestUser docente = escuela.user(Role.PROFESSOR);
		TestSession session = escuela.signIn(Role.PROFESSOR);
		requireSecondFactor(escuela);
		String challenge = challenge(escuela, docente);
		String code = mails.lastCodeTo(docente.email());

		assertThat(change(session, docente.password())).isEqualTo(204);

		assertThat(reply(verification(challenge, code))).isEqualTo(
				new Reply(401, "urn:aulaquest:problem:invalid-credentials"));
		assertThat(openSessions(docente.id())).isZero();
	}

	@Test
	void quien_cambio_su_clave_no_termina_una_baja_con_la_anterior() throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);
		TestUser docente = escuela.user(Role.PROFESSOR);
		TestSession session = escuela.signIn(Role.ADMIN);
		RestTestClient signedIn = escuela.as(Role.ADMIN);

		List<Object> results = whileHolding(() -> lockRow(admin),
				List.of(() -> change(session, admin.password()), () -> reply(signedIn.post()
						.uri("/api/v1/accounts/{id}/deactivation", docente.id()).contentType(MediaType.APPLICATION_JSON)
						.body(Map.of("currentPassword", admin.password(), "email", docente.email())).exchange())));

		assertThat(results).containsExactly(204, new Reply(401, "urn:aulaquest:problem:invalid-credentials"));
		assertThat(jdbc.queryForObject("select status from identity_account where id = ?", String.class,
				docente.id())).isEqualTo("ACTIVE");
	}

	@Test
	void un_enlace_de_clave_pedido_con_el_correo_que_la_cuenta_deja_de_tener_no_sale() throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser admin = uniqueEmail(escuela, escuela.user(Role.ADMIN));
		int before = mails.countTo(admin.email());

		List<Object> results = whileHolding(() -> {
			lockRow(admin);
			jdbc.update("update identity_account set email = ? where id = ?", "otro@" + escuela.slug() + ".test",
					admin.id());
		}, List.of(() -> reply(http.post().uri("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", escuela.slug(), "email", admin.email())).exchange()).status()));

		assertThat(results).containsExactly(204);
		assertThat(mails.countTo(admin.email())).isEqualTo(before);
		assertThat(jdbc.queryForObject("select count(*) from identity_one_time_token where account_id = ?",
				Integer.class, admin.id())).isZero();
	}

	/** El pedido que cambia la clave de la cuenta, armado de antemano: después solo se manda. */
	private Supplier<Integer> changer(String change, TestOrganization escuela, TestUser admin) {
		switch (change) {
			case "recuperacion" -> {
				String code = recovery.issue(escuela.slug(), admin.email()).code();
				return () -> reply(http.post().uri("/api/v1/auth/admin-recovery").contentType(MediaType.APPLICATION_JSON)
						.body(Map.of("token", code, "email", admin.email(), "password", PASSWORD)).exchange()).status();
			}
			case "cambio-con-sesion" -> {
				TestSession session = TestOrganization.sessionIn(escuela.login(admin.email(), admin.password())
						.expectStatus().isOk().returnResult(Void.class));
				return () -> change(session, admin.password());
			}
			default -> {
				http.post().uri("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
						.body(Map.of("organization", escuela.slug(), "email", admin.email())).exchange()
						.expectStatus().isNoContent();
				String token = mails.lastTokenTo(admin.email());
				return () -> reply(http.post().uri("/api/v1/auth/password/reset/confirm")
						.contentType(MediaType.APPLICATION_JSON)
						.body(Map.of("token", token, "newPassword", PASSWORD)).exchange()).status();
			}
		}
	}

	private int change(TestSession session, String current) {
		return reply(http.post().uri("/api/v1/auth/password/change").cookie(TestSession.ACCESS_COOKIE,
				session.accessToken()).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("currentPassword", current, "newPassword", PASSWORD)).exchange()).status();
	}

	/** Los correos de las organizaciones de prueba se repiten: acá se mira qué le llega a cada uno. */
	private TestUser uniqueEmail(TestOrganization escuela, TestUser user) {
		String email = "unico@" + escuela.slug() + ".test";
		jdbc.update("update identity_account set email = ? where id = ?", email, user.id());
		return new TestUser(user.id(), email, user.password());
	}

	private void requireSecondFactor(TestOrganization escuela) {
		jdbc.update("update identity_organization set email_second_factor = true where id = ?", escuela.id());
	}

	private void lockRow(TestUser user) {
		jdbc.queryForList("select id from identity_account where id = ? for update", user.id());
	}

	private String challenge(TestOrganization escuela, TestUser user) {
		Map<String, Object> body = escuela.login(user.email(), user.password()).expectStatus().isAccepted()
				.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { }).returnResult().getResponseBody();
		return (String) body.get("challengeId");
	}

	private RestTestClient.ResponseSpec verification(String challenge, String code) {
		return http.post().uri("/api/v1/auth/2fa/verify").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("challengeId", challenge, "code", code)).exchange();
	}

	private record Reply(int status, String type) {
	}

	private static Reply reply(RestTestClient.ResponseSpec response) {
		var result = response.expectBody(new ParameterizedTypeReference<Map<String, Object>>() { }).returnResult();
		Map<String, Object> body = result.getResponseBody();
		return new Reply(result.getStatus().value(), body == null ? null : (String) body.get("type"));
	}

	private int openSessions(UUID account) {
		return jdbc.queryForObject("select count(*) from identity_session where account_id = ? and revoked_at is null",
				Integer.class, account);
	}

	private int challenges(UUID account) {
		return jdbc.queryForObject("select count(*) from identity_login_challenge where account_id = ?", Integer.class,
				account);
	}

	/** Toma filas, larga los pedidos de a uno esperando que cada uno quede frenado, y confirma. */
	private List<Object> whileHolding(Runnable take, List<Supplier<Object>> requests) throws Exception {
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
			List<Future<Object>> responses = new ArrayList<>();
			for (Supplier<Object> request : requests) {
				responses.add(threads.submit(request::get));
				// Sin fallar acá si no se frena: lo que dice si estuvo bien es el resultado.
				for (int i = 0; i < 200 && waiting() < responses.size() && !responses.getLast().isDone(); i++) {
					Thread.sleep(25);
				}
			}
			release.countDown();
			holder.get(10, TimeUnit.SECONDS);
			List<Object> results = new ArrayList<>();
			for (Future<Object> response : responses) {
				results.add(response.get(20, TimeUnit.SECONDS));
			}
			return results;
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	private int waiting() {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike '%identity%'", Integer.class);
	}
}
