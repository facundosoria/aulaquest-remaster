package com.aulaquest.identity;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import com.aulaquest.identity.application.IdentitySettings;
import com.aulaquest.identity.domain.RefreshToken;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.testsupport.TestSession.REFRESH_COOKIE;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * La hora se toma después del bloqueo ({@code AGENTS.md}, "Cómo se trabaja" n.º 10, {@code carrera-sin-bloqueo}):
 * el test toma la fila en su propia transacción, espera a que el pedido quede trabado en ella, deja pasar el
 * vencimiento y recién ahí la suelta. Lo que el pedido decide con la hora tiene que verse con la de después de
 * esperar. Como {@code challenges.HoraDespuesDelBloqueoIT}.
 */
@IntegrationTest
class HoraDespuesDelBloqueoIT {

	private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };
	private static final String PROBLEM = "urn:aulaquest:problem:";
	private static final String WRONG = "otra clave distinta";
	private static final String NEW_PASSWORD = "una clave nueva y larga";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final SentMails mails;
	private final IdentitySettings settings;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	HoraDespuesDelBloqueoIT(RestTestClient http, TestOrganizations organizations, SentMails mails,
			IdentitySettings settings, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.http = http;
		this.organizations = organizations;
		this.mails = mails;
		this.settings = settings;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/**
	 * {@code AttemptGuard}: quien entra mientras otro pedido tiene el contador, y el bloqueo termina en el medio,
	 * ya no está bloqueado. Con la hora de antes de esperar recibía 429.
	 */
	@Test
	void un_login_que_espera_el_contador_mientras_termina_el_bloqueo_entra() throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser admin = escuela.user(Role.ADMIN);
		for (int i = 0; i < 5; i++) {
			escuela.login(admin.email(), WRONG).expectStatus().isUnauthorized();
		}
		escuela.login(admin.email(), WRONG).expectStatus().isEqualTo(429);
		Instant termina = enDosSegundos();
		jdbc.update("UPDATE identity_attempt_counter SET locked_until = ? WHERE organization_id = ? AND bucket = 'LOGIN'",
				Timestamp.from(termina), escuela.id());

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(
				"SELECT id FROM identity_attempt_counter WHERE organization_id = ? AND bucket = 'LOGIN' FOR UPDATE",
				escuela.id(), "identity_attempt_counter", termina, null,
				() -> escuela.login(admin.email(), admin.password()).expectBody(MAPA).returnResult());

		assertThat(trabado.trabadoA()).as("el login espera el contador antes de que termine el bloqueo").isBefore(termina);
		assertThat(trabado.respuesta().getStatus().value()).as(String.valueOf(trabado.respuesta().getResponseBody()))
				.isEqualTo(200);
		// Entrar bien lo deja en cero, también con la hora de después.
		assertThat(jdbc.queryForObject("SELECT updated_at FROM identity_attempt_counter WHERE organization_id = ?"
				+ " AND bucket = 'LOGIN'", Timestamp.class, escuela.id()).toInstant()).isAfterOrEqualTo(trabado.soltado());
	}

	/**
	 * {@code PasswordService.confirmReset}: un enlace que vence mientras el pedido espera la fila del token no
	 * sirve, y la clave no cambia. Con la hora de antes de esperar, se aceptaba.
	 */
	@Test
	void un_enlace_que_vence_mientras_el_pedido_espera_el_token_no_sirve() throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser alumno = escuela.user(Role.STUDENT);
		http.post().uri("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", escuela.slug(), "email", alumno.email()))
				.exchange().expectStatus().isNoContent();
		String token = mails.lastTokenTo(alumno.email());
		Instant vence = enDosSegundos();
		jdbc.update("UPDATE identity_one_time_token SET expires_at = ? WHERE account_id = ?", Timestamp.from(vence),
				alumno.id());

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(
				"SELECT id FROM identity_one_time_token WHERE account_id = ? FOR UPDATE", alumno.id(),
				"identity_one_time_token", vence, null,
				() -> http.post().uri("/api/v1/auth/password/reset/confirm").contentType(MediaType.APPLICATION_JSON)
						.body(Map.of("token", token, "newPassword", NEW_PASSWORD))
						.exchange().expectBody(MAPA).returnResult());

		assertThat(trabado.trabadoA()).as("el pedido espera el token antes de que venza").isBefore(vence);
		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(400);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "invalid-link");
		escuela.login(alumno.email(), NEW_PASSWORD).expectStatus().isUnauthorized();
		escuela.login(alumno.email(), alumno.password()).expectStatus().isOk();
	}

	/**
	 * {@code SecondFactorService.verify}: el código correcto de un desafío que vence mientras el pedido espera
	 * la fila no deja entrar. Con la hora de antes de esperar, entraba.
	 */
	@Test
	void un_codigo_que_vence_mientras_el_pedido_espera_el_desafio_no_deja_entrar() throws Exception {
		TestOrganization escuela = organizations.createWithSecondFactor();
		UUID desafio = desafioDe(escuela, Role.PROFESSOR);
		String code = mails.lastCodeTo(escuela.user(Role.PROFESSOR).email());
		Instant vence = vencerEnDosSegundos(desafio);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabarDesafio(desafio, vence,
				() -> http.post().uri("/api/v1/auth/2fa/verify").contentType(MediaType.APPLICATION_JSON)
						.body(Map.of("challengeId", desafio.toString(), "code", code))
						.exchange().expectBody(MAPA).returnResult());

		assertThat(trabado.trabadoA()).as("el pedido espera el desafío antes de que venza").isBefore(vence);
		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(400);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "invalid-code");
		assertThat(jdbc.queryForObject("SELECT consumed_at FROM identity_login_challenge WHERE id = ?", Timestamp.class,
				desafio)).isNull();
	}

	/**
	 * {@code SecondFactorService.resend}: un desafío que vence mientras el pedido espera la fila no se renueva.
	 * Con la hora de antes de esperar, se renovaba por cinco minutos más.
	 */
	@Test
	void un_desafio_que_vence_mientras_el_pedido_espera_no_se_renueva() throws Exception {
		TestOrganization escuela = organizations.createWithSecondFactor();
		UUID desafio = desafioDe(escuela, Role.STUDENT);
		Instant vence = vencerEnDosSegundos(desafio);

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabarDesafio(desafio, vence,
				() -> http.post().uri("/api/v1/auth/2fa/resend").contentType(MediaType.APPLICATION_JSON)
						.body(Map.of("challengeId", desafio.toString()))
						.exchange().expectBody(MAPA).returnResult());

		assertThat(trabado.trabadoA()).as("el pedido espera el desafío antes de que venza").isBefore(vence);
		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(400);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "invalid-code");
		assertThat(jdbc.queryForObject("SELECT expires_at FROM identity_login_challenge WHERE id = ?", Timestamp.class,
				desafio).toInstant()).isEqualTo(vence);
	}

	/**
	 * {@code SessionService.refresh} (criterios 6 y 7): dos renovaciones a la vez con el mismo token. La otra
	 * (la transacción del test) lo usa y tiene la fila mientras pasa la gracia de reuso; esta, al tener la fila,
	 * ve ese uso y la hora de después: es reuso fuera de la gracia, 401 y la sesión cerrada. Leyendo el token sin
	 * bloqueo y con la hora de antes salía como primer uso y renovaba.
	 */
	@Test
	void una_renovacion_que_espera_a_otra_con_el_mismo_token_ve_su_uso() throws Exception {
		TestOrganization escuela = organizations.create();
		TestSession sesion = escuela.signIn(Role.STUDENT);
		Map<String, Object> token = jdbc.queryForMap("SELECT id, session_id FROM identity_refresh_token WHERE token_hash = ?",
				RefreshToken.hash(sesion.refreshToken()));
		// Usado justo antes de que se cumpla la gracia: la renovación que espera la fila decide después.
		Instant usado = Instant.now().minus(settings.refreshReuseGrace()).plusSeconds(2).truncatedTo(ChronoUnit.MICROS);
		Instant terminaLaGracia = usado.plus(settings.refreshReuseGrace());

		Trabado<EntityExchangeResult<Map<String, Object>>> trabado = trabar(
				"SELECT id FROM identity_refresh_token WHERE id = ? FOR UPDATE", (UUID) token.get("id"),
				"identity_refresh_token", terminaLaGracia,
				id -> jdbc.update("UPDATE identity_refresh_token SET used_at = ? WHERE id = ?", Timestamp.from(usado), id),
				() -> http.post().uri("/api/v1/auth/refresh").cookie(REFRESH_COOKIE, sesion.refreshToken())
						.exchange().expectBody(MAPA).returnResult());

		assertThat(trabado.trabadoA()).as("la renovación espera el token antes de que termine la gracia")
				.isBefore(terminaLaGracia);
		assertThat(trabado.respuesta().getStatus().value()).isEqualTo(401);
		assertThat(trabado.respuesta().getResponseBody()).containsEntry("type", PROBLEM + "session-closed");
		assertThat(jdbc.queryForObject("SELECT revoked_reason FROM identity_session WHERE id = ?", String.class,
				token.get("session_id"))).isEqualTo("REFRESH_REUSE");
		assertThat(jdbc.queryForObject("SELECT used_at FROM identity_refresh_token WHERE id = ?", Timestamp.class,
				token.get("id")).toInstant()).as("la hora del primer uso no se pisa").isEqualTo(usado);
	}

	private UUID desafioDe(TestOrganization escuela, Role role) {
		TestUser user = escuela.user(role);
		String[] id = new String[1];
		escuela.login(user.email(), user.password()).expectStatus().isAccepted()
				.expectBody().jsonPath("$.challengeId").value(String.class, value -> id[0] = value);
		return UUID.fromString(id[0]);
	}

	private Instant vencerEnDosSegundos(UUID desafio) {
		Instant vence = enDosSegundos();
		jdbc.update("UPDATE identity_login_challenge SET expires_at = ? WHERE id = ?", Timestamp.from(vence), desafio);
		return vence;
	}

	/** En la hora de la JVM, que es la que usa la aplicación, y en microsegundos, como lo guarda PostgreSQL. */
	private static Instant enDosSegundos() {
		return Instant.now().plusSeconds(2).truncatedTo(ChronoUnit.MICROS);
	}

	private <T> Trabado<T> trabarDesafio(UUID desafio, Instant soltarDespuesDe, Callable<T> pedido) throws Exception {
		return trabar("SELECT id FROM identity_login_challenge WHERE id = ? FOR UPDATE", desafio,
				"identity_login_challenge", soltarDespuesDe, null, pedido);
	}

	/**
	 * Toma la fila con {@code tomar} en una transacción del test (y, si hay {@code yMientras}, la cambia en esa
	 * misma transacción), larga el pedido, espera a que esté trabado en {@code tabla}, deja pasar el tiempo
	 * hasta {@code soltarDespuesDe} y suelta.
	 */
	private <T> Trabado<T> trabar(String tomar, UUID fila, String tabla, Instant soltarDespuesDe, Consumer<UUID> yMientras,
			Callable<T> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(2);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList(tomar, fila);
				if (yMientras != null) {
					yMientras.accept(fila);
				}
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<T> respuesta = hilos.submit(pedido);
			for (int i = 0; i < 200 && esperando(tabla) < 1; i++) {
				Thread.sleep(25);
			}
			assertThat(esperando(tabla)).as("el pedido espera la fila de " + tabla).isPositive();
			Instant trabadoA = Instant.now();
			Duration falta = Duration.between(Instant.now(), soltarDespuesDe);
			if (!falta.isNegative()) {
				Thread.sleep(falta.toMillis() + 200);
			}
			Instant soltado = Instant.now().truncatedTo(ChronoUnit.MICROS);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			return new Trabado<>(respuesta.get(20, TimeUnit.SECONDS), trabadoA, soltado);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private record Trabado<T>(T respuesta, Instant trabadoA, Instant soltado) {
	}

	private int esperando(String tabla) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class, "%" + tabla + "%");
	}
}
