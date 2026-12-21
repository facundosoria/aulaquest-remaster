package com.aulaquest.identity;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.identity.domain.LoginChallenge;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.testsupport.TestSession.ACCESS_COOKIE;
import static com.aulaquest.testsupport.TestSession.REFRESH_COOKIE;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lo que se sella con la hora después de un {@code UPDATE} o un {@code DELETE} que puede esperar una fila lleva la
 * hora de después de esperar ({@code AGENTS.md}, "Cómo se trabaja" n.º 10, {@code carrera-sin-bloqueo}): el test
 * toma la fila en su propia transacción, espera a que el pedido quede trabado en ella, deja pasar un segundo y
 * la suelta. Con la hora de antes de esperar, la sesión quedaba cerrada antes de lo que hizo quien la tenía, y el
 * desafío nuevo vencía antes de sus cinco minutos. También el criterio 6 de {@code identity-entrar} con la carrera.
 */
@IntegrationTest
class SellosDespuesDelBloqueoIT {

	private static final String NEW_PASSWORD = "una clave nueva y larga";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final SentMails mails;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	SellosDespuesDelBloqueoIT(RestTestClient http, TestOrganizations organizations, SentMails mails, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.http = http;
		this.organizations = organizations;
		this.mails = mails;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** {@code SessionService.logout}: la sesión se cierra con la hora de después de esperar su fila. */
	@Test
	void salir_mientras_otro_tiene_la_sesion_la_cierra_con_la_hora_de_despues() throws Exception {
		TestSession sesion = organizations.create().signIn(Role.STUDENT);
		UUID sesionId = sesionDe(sesion);

		Trabado<Integer> trabado = trabar(sesionId, 1,
				() -> http.post().uri("/api/v1/auth/logout").cookie(REFRESH_COOKIE, sesion.refreshToken())
						.exchange().returnResult().getStatus().value());

		assertThat(trabado.respuestas()).containsExactly(204);
		assertThat(revocada(sesionId)).as("la hora del cierre es la de después del bloqueo")
				.isAfterOrEqualTo(trabado.soltado());
	}

	/** {@code PasswordService.change}: cambiar la clave cierra las sesiones con la hora de después de esperarlas. */
	@Test
	void cambiar_la_clave_mientras_otro_tiene_una_sesion_la_cierra_con_la_hora_de_despues() throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser alumno = escuela.user(Role.STUDENT);
		TestSession conLaQuePide = escuela.signIn(Role.STUDENT);
		UUID otra = sesionDe(escuela.signIn(Role.STUDENT));

		Trabado<Integer> trabado = trabar(otra, 1, () -> http.post().uri("/api/v1/auth/password/change")
				.cookie(ACCESS_COOKIE, conLaQuePide.accessToken()).contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("currentPassword", alumno.password(), "newPassword", NEW_PASSWORD))
				.exchange().returnResult().getStatus().value());

		assertThat(trabado.respuestas()).containsExactly(204);
		assertThat(revocada(otra)).isAfterOrEqualTo(trabado.soltado());
		assertThat(revocada(sesionDe(conLaQuePide))).isAfterOrEqualTo(trabado.soltado());
	}

	/** {@code PasswordService.confirmReset}: lo mismo con el enlace de recupero. */
	@Test
	void confirmar_el_recupero_mientras_otro_tiene_una_sesion_la_cierra_con_la_hora_de_despues() throws Exception {
		TestOrganization escuela = organizations.create();
		TestUser alumno = escuela.user(Role.STUDENT);
		UUID sesionId = sesionDe(escuela.signIn(Role.STUDENT));
		http.post().uri("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", escuela.slug(), "email", alumno.email()))
				.exchange().expectStatus().isNoContent();
		String token = mails.lastTokenTo(alumno.email());

		Trabado<Integer> trabado = trabar(sesionId, 1,
				() -> http.post().uri("/api/v1/auth/password/reset/confirm").contentType(MediaType.APPLICATION_JSON)
						.body(Map.of("token", token, "newPassword", NEW_PASSWORD))
						.exchange().returnResult().getStatus().value());

		assertThat(trabado.respuestas()).containsExactly(204);
		assertThat(revocada(sesionId)).isAfterOrEqualTo(trabado.soltado());
		assertThat(jdbc.queryForObject("SELECT used_at FROM identity_one_time_token WHERE account_id = ?",
				Timestamp.class, alumno.id()).toInstant()).as("el enlace se gastó con su propia hora")
				.isBeforeOrEqualTo(revocada(sesionId));
	}

	/**
	 * {@code SecondFactorService.challenge}: entrar otra vez borra el desafío anterior, que otro pedido tiene; el
	 * desafío nuevo vence a los cinco minutos de después de esperar, no de antes.
	 */
	@Test
	void un_desafio_nuevo_que_espera_al_anterior_vence_a_los_cinco_minutos_de_despues() throws Exception {
		TestOrganization escuela = organizations.createWithSecondFactor();
		TestUser docente = escuela.user(Role.PROFESSOR);
		escuela.login(docente.email(), docente.password()).expectStatus().isAccepted();
		UUID anterior = jdbc.queryForObject("SELECT id FROM identity_login_challenge WHERE account_id = ?", UUID.class,
				docente.id());

		Trabado<Integer> trabado = trabar("SELECT id FROM identity_login_challenge WHERE id = ? FOR UPDATE", anterior,
				"identity_login_challenge", 1, () -> escuela.login(docente.email(), docente.password()).returnResult()
						.getStatus().value());

		assertThat(trabado.respuestas()).containsExactly(202);
		assertThat(jdbc.queryForObject("SELECT expires_at FROM identity_login_challenge WHERE account_id = ?",
				Timestamp.class, docente.id()).toInstant()).isAfterOrEqualTo(trabado.soltado().plus(LoginChallenge.CODE_TTL));
	}

	/**
	 * Criterio 6 de {@code identity-entrar} con la carrera: dos renovaciones a la vez con el mismo token, dentro de
	 * la gracia de reuso. Las dos esperan la sesión; la primera la renueva y la segunda ve ese uso dentro de la
	 * gracia: las dos 200, la sesión sigue abierta y el token tiene un solo uso, el de la primera.
	 */
	@Test
	void dos_renovaciones_a_la_vez_dentro_de_la_gracia_responden_las_dos_200() throws Exception {
		TestSession sesion = organizations.create().signIn(Role.STUDENT);
		UUID sesionId = sesionDe(sesion);
		Callable<Integer> renovar = () -> http.post().uri("/api/v1/auth/refresh")
				.cookie(REFRESH_COOKIE, sesion.refreshToken()).exchange().returnResult().getStatus().value();

		Trabado<Integer> trabado = trabar(sesionId, 2, renovar, renovar);

		assertThat(trabado.respuestas()).containsExactly(200, 200);
		assertThat(jdbc.queryForObject("SELECT revoked_at FROM identity_session WHERE id = ?", Timestamp.class, sesionId))
				.as("la sesión sigue abierta").isNull();
		Instant usado = jdbc.queryForObject("SELECT used_at FROM identity_refresh_token WHERE token_hash = ?",
				Timestamp.class, RefreshToken.hash(sesion.refreshToken())).toInstant();
		assertThat(usado).as("el primer uso, con la hora de después de esperar").isAfterOrEqualTo(trabado.soltado());
		assertThat(jdbc.queryForObject("SELECT refreshed_at FROM identity_session WHERE id = ?", Timestamp.class,
				sesionId).toInstant()).as("la última renovación no es anterior al primer uso").isAfterOrEqualTo(usado);
	}

	private UUID sesionDe(TestSession sesion) {
		return jdbc.queryForObject("SELECT session_id FROM identity_refresh_token WHERE token_hash = ?", UUID.class,
				RefreshToken.hash(sesion.refreshToken()));
	}

	private Instant revocada(UUID sesion) {
		return jdbc.queryForObject("SELECT revoked_at FROM identity_session WHERE id = ?", Timestamp.class, sesion)
				.toInstant();
	}

	@SafeVarargs
	private <T> Trabado<T> trabar(UUID sesion, int esperan, Callable<T>... pedidos) throws Exception {
		return trabar("SELECT id FROM identity_session WHERE id = ? FOR UPDATE", sesion, "identity_session", esperan,
				pedidos);
	}

	/**
	 * Toma la fila con {@code tomar} en una transacción del test, larga los pedidos, espera a que {@code esperan}
	 * conexiones estén trabadas en {@code tabla}, deja pasar un segundo y suelta.
	 */
	@SafeVarargs
	private <T> Trabado<T> trabar(String tomar, UUID fila, String tabla, int esperan, Callable<T>... pedidos)
			throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(pedidos.length + 1);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList(tomar, fila);
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			List<Future<T>> enCurso = new ArrayList<>();
			for (Callable<T> pedido : pedidos) {
				enCurso.add(hilos.submit(pedido));
			}
			for (int i = 0; i < 200 && esperando(tabla) < esperan; i++) {
				Thread.sleep(25);
			}
			assertThat(esperando(tabla)).as("los pedidos esperan la fila de " + tabla).isEqualTo(esperan);
			Thread.sleep(Duration.ofSeconds(1).toMillis());
			Instant soltado = Instant.now().truncatedTo(ChronoUnit.MICROS);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			List<T> respuestas = new ArrayList<>();
			for (Future<T> respuesta : enCurso) {
				respuestas.add(respuesta.get(20, TimeUnit.SECONDS));
			}
			return new Trabado<>(respuestas, soltado);
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private record Trabado<T>(List<T> respuestas, Instant soltado) {
	}

	private int esperando(String tabla) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE ?", Integer.class, "%" + tabla + "%");
	}
}
