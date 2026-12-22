package com.aulaquest.practical;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.practical.domain.GitConnection;
import com.aulaquest.practical.domain.GitInstallFlow;
import com.aulaquest.practical.domain.port.GitConnections;
import com.aulaquest.practical.domain.port.GitInstallFlows;
import com.aulaquest.practical.domain.port.RowLocks;
import com.aulaquest.testsupport.FakeGitHub;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La conexión de la organización con GitHub (criterios 1 a 5 y 32), con el adaptador de verdad contra
 * {@link FakeGitHub}. Las carreras toman en una transacción del test la fila por la que compite el pedido, esperan a
 * que quede trabado en ella y recién ahí la sueltan.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class ConexionGitIT {

	private static final String BASE = "/api/v1/practical/git";
	private static final String FRONT = "https://app.aulaquest.test";
	private static final String PROBLEM = "urn:aulaquest:problem:";
	private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };
	private static final HttpClient SIN_SEGUIR = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
			.build();

	@Autowired
	private TestOrganizations organizations;
	@Autowired
	private FakeGitHub gitHub;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PlatformTransactionManager transactions;
	@Autowired
	private DataSource dataSource;
	@Autowired
	private RowLocks locks;
	@Autowired
	private GitInstallFlows installFlows;
	@Autowired
	private GitConnections gitConnections;
	@LocalServerPort
	private int port;

	@AfterEach
	void sanar() {
		gitHub.heal();
	}

	/** Una cuenta de GitHub con la App instalada. */
	private record Cuenta(long instalacion, String login) {

		Map<String, String> admin() {
			return Map.of(login, "admin");
		}
	}

	private Cuenta cuenta(String tipo) {
		Cuenta cuenta = new Cuenta(ThreadLocalRandom.current().nextLong(1, 1_000_000_000_000L),
				"gh-" + UUID.randomUUID().toString().substring(0, 18));
		gitHub.installation(cuenta.instalacion(), cuenta.login(), tipo);
		return cuenta;
	}

	private Cuenta cuenta() {
		return cuenta("Organization");
	}

	// --- Criterio 1 ---

	@Test
	void pedir_la_conexion_deja_solo_el_hash_del_state_y_el_segundo_pedido_anula_el_primero() {
		TestOrganization escuela = organizations.create();
		Instant antes = Instant.now();

		Map<String, Object> respuesta = pedirConexion(escuela);
		String primero = state(respuesta);

		assertThat((String) respuesta.get("installUrl"))
				.startsWith(gitHub.url() + "/apps/" + FakeGitHub.APP_SLUG + "/installations/new?state=");
		assertThat(Instant.parse((String) respuesta.get("expiresAt")))
				.isBetween(antes.plus(Duration.ofMinutes(15)).minusSeconds(2), Instant.now().plus(Duration.ofMinutes(15)));
		Map<String, Object> fila = jdbc.queryForMap(
				"SELECT * FROM practical_git_install_flow WHERE organization_id = ?", escuela.id());
		assertThat(fila).containsEntry("state_hash", sha256(primero))
				.containsEntry("requested_by", escuela.user(Role.ADMIN).id());
		assertThat(fila.values()).noneMatch(valor -> String.valueOf(valor).contains(primero));

		String segundo = state(pedirConexion(escuela));
		Cuenta cuenta = cuenta();

		assertThat(callback(primero, cuenta, gitHub.code(cuenta.admin(), cuenta.instalacion())))
				.isEqualTo(FRONT + "/git-error?result=invalid_state");
		assertThat(conexiones(escuela)).isZero();
		assertThat(callback(segundo, cuenta, gitHub.code(cuenta.admin(), cuenta.instalacion())))
				.isEqualTo(FRONT + "/admin/git?result=connected");
	}

	// --- Criterios 2 y 4 ---

	@Test
	void conecta_gasta_el_state_y_solo_el_administrador_ve_la_conexion_sin_ningun_token(CapturedOutput log) {
		TestOrganization escuela = organizations.create();
		assertThat(ver(escuela)).containsEntry("status", "NONE").containsEntry("accountLogin", null);
		Cuenta cuenta = cuenta();
		String state = state(pedirConexion(escuela));
		String code = gitHub.code(cuenta.admin(), cuenta.instalacion());

		HttpResponse<String> vuelta = llamarCallback(state, String.valueOf(cuenta.instalacion()), code);

		assertThat(vuelta.statusCode()).isEqualTo(302);
		assertThat(vuelta.headers().firstValue("Location")).contains(FRONT + "/admin/git?result=connected");
		assertThat(vuelta.headers().firstValue("Referrer-Policy")).contains("no-referrer");
		assertThat(vuelta.body()).isEmpty();
		EntityExchangeResult<String> vista = escuela.as(Role.ADMIN).get().uri(BASE + "/connection").exchange()
				.expectStatus().isOk().expectBody(String.class).returnResult();
		assertThat(vista.getResponseBody()).doesNotContain(gitHub.secrets().toArray(String[]::new));
		assertThat(ver(escuela)).containsEntry("provider", "GITHUB").containsEntry("status", "ACTIVE")
				.containsEntry("accountLogin", cuenta.login())
				.containsEntry("connectedBy", escuela.user(Role.ADMIN).id().toString()).containsKey("connectedAt")
				.extractingByKey("installationId").extracting(id -> ((Number) id).longValue())
				.isEqualTo(cuenta.instalacion());

		// El mismo state, con un code nuevo y otra instalación: ya está gastado.
		Cuenta otra = cuenta();
		assertThat(callback(state, otra, gitHub.code(otra.admin(), otra.instalacion())))
				.isEqualTo(FRONT + "/git-error?result=invalid_state");
		assertThat(ver(escuela)).containsEntry("accountLogin", cuenta.login());
		assertThat(log.getAll()).doesNotContain(gitHub.secrets().toArray(String[]::new))
				.doesNotContain(state, cuenta.login());
	}

	@Test
	void solo_el_administrador_pide_ve_y_desconecta() {
		TestOrganization escuela = organizations.create();

		for (Role rol : List.of(Role.GESTOR, Role.PROFESSOR, Role.STUDENT)) {
			RestTestClient cliente = escuela.as(rol);
			cliente.post().uri(BASE + "/github/connection-requests").exchange().expectStatus().isForbidden();
			cliente.get().uri(BASE + "/connection").exchange().expectStatus().isForbidden();
			cliente.delete().uri(BASE + "/connection").exchange().expectStatus().isForbidden();
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM practical_git_install_flow WHERE organization_id = ?",
				Integer.class, escuela.id())).isZero();
	}

	// --- Criterio 3 ---

	@Test
	void un_state_desconocido_vencido_o_que_no_vino_no_conecta() {
		TestOrganization escuela = organizations.create();
		Cuenta cuenta = cuenta();
		String vencido = state(pedirConexion(escuela));
		jdbc.update("UPDATE practical_git_install_flow SET expires_at = now() - interval '1 second'"
				+ " WHERE organization_id = ?", escuela.id());

		for (String state : new String[] {vencido, "nadie-lo-emitio", "", "x".repeat(129), "' OR 1=1 --", null}) {
			assertThat(callback(state, cuenta, gitHub.code(cuenta.admin(), cuenta.instalacion())))
					.isEqualTo(FRONT + "/git-error?result=invalid_state");
		}
		assertThat(conexiones(escuela)).isZero();
	}

	@Test
	void quien_no_administra_la_cuenta_de_github_no_conecta() {
		TestOrganization escuela = organizations.create();
		Cuenta cuenta = cuenta();
		long id = cuenta.instalacion();
		Map<String, String> casos = new LinkedHashMap<>();
		// Administra la organización pero no ve la instalación; y al revés, de varias formas.
		casos.put("no ve la instalación", gitHub.code(cuenta.admin()));
		casos.put("solo miembro", gitHub.code(Map.of(cuenta.login(), "member"), id));
		casos.put("invitación sin aceptar", gitHub.code(Map.of(cuenta.login(), "pending:admin"), id));
		casos.put("administra otra", gitHub.code(Map.of("otra-organizacion", "admin"), id));
		casos.put("no es miembro", gitHub.code(id));
		casos.put("code que no es", "code_inventado");

		casos.forEach((caso, code) -> assertThat(intentar(escuela, String.valueOf(id), code)).as(caso)
				.isEqualTo(FRONT + "/admin/git?result=not_authorized"));
		assertThat(intentar(escuela, String.valueOf(id), null)).isEqualTo(FRONT + "/admin/git?result=not_authorized");
		assertThat(conexiones(escuela)).isZero();
	}

	@Test
	void sin_el_permiso_members_de_la_app_no_se_puede_comprobar_y_no_conecta(CapturedOutput log) {
		TestOrganization escuela = organizations.create();
		Cuenta cuenta = cuenta();
		gitHub.withoutMembersPermission();

		assertThat(intentar(escuela, String.valueOf(cuenta.instalacion()),
				gitHub.code(cuenta.admin(), cuenta.instalacion()))).isEqualTo(FRONT + "/admin/git?result=not_authorized");

		assertThat(conexiones(escuela)).isZero();
		assertThat(log.getAll()).contains("members: read").doesNotContain(cuenta.login());
	}

	@Test
	void una_instalacion_que_no_existe_o_un_id_que_no_es_un_numero_no_conecta() {
		TestOrganization escuela = organizations.create();
		Cuenta cuenta = cuenta();

		for (String id : new String[] {null, "", "abc", "-1", "0", "1e3", "99999999999999999999", "9223372036854775807"}) {
			assertThat(intentar(escuela, id, gitHub.code(cuenta.admin(), cuenta.instalacion()))).as("id %s", id)
					.isEqualTo(FRONT + "/admin/git?result=not_authorized");
		}
		assertThat(conexiones(escuela)).isZero();
	}

	@Test
	void la_cuenta_de_un_usuario_no_conecta_y_solo_se_le_dice_a_quien_la_ve() {
		TestOrganization escuela = organizations.create();
		Cuenta persona = cuenta("User");
		String id = String.valueOf(persona.instalacion());

		assertThat(intentar(escuela, id, gitHub.code(persona.instalacion())))
				.isEqualTo(FRONT + "/admin/git?result=not_organization");
		assertThat(intentar(escuela, id, gitHub.code())).isEqualTo(FRONT + "/admin/git?result=not_authorized");
		assertThat(conexiones(escuela)).isZero();
	}

	@Test
	void una_instalacion_es_de_una_sola_organizacion() {
		TestOrganization primera = organizations.create();
		TestOrganization segunda = organizations.create();
		Cuenta cuenta = cuenta();
		assertThat(conectar(primera, cuenta)).isEqualTo(FRONT + "/admin/git?result=connected");

		assertThat(conectar(segunda, cuenta)).isEqualTo(FRONT + "/admin/git?result=already_connected");

		assertThat(conexiones(segunda)).isZero();
		assertThat(ver(primera)).containsEntry("status", "ACTIVE");
	}

	@Test
	void quien_pidio_el_flujo_y_ya_no_administra_no_conecta() {
		for (String cambio : List.of("role = 'PROFESSOR'", "status = 'SUSPENDED'")) {
			TestOrganization escuela = organizations.create();
			Cuenta cuenta = cuenta();
			String state = state(pedirConexion(escuela));
			jdbc.update("UPDATE identity_account SET " + cambio + " WHERE id = ?", escuela.user(Role.ADMIN).id());

			assertThat(callback(state, cuenta, gitHub.code(cuenta.admin(), cuenta.instalacion()))).as(cambio)
					.isEqualTo(FRONT + "/admin/git?result=not_authorized");
			assertThat(conexiones(escuela)).isZero();
		}
	}

	@Test
	void si_github_falla_no_conecta_el_state_queda_gastado_y_no_sale_nada_de_github(CapturedOutput log) {
		TestOrganization escuela = organizations.create();
		Cuenta cuenta = cuenta();
		for (String ruta : List.of("/app/installations/", "/login/oauth/access_token", "/user/installations",
				"/user/memberships/")) {
			String state = state(pedirConexion(escuela));
			String code = gitHub.code(cuenta.admin(), cuenta.instalacion());
			gitHub.failing(ruta, 500);

			HttpResponse<String> vuelta = llamarCallback(state, String.valueOf(cuenta.instalacion()), code);

			assertThat(vuelta.headers().firstValue("Location")).as(ruta).contains(FRONT + "/admin/git?result=failed");
			assertThat(vuelta.body()).isEmpty();
			gitHub.heal();
			assertThat(callback(state, cuenta, code)).isEqualTo(FRONT + "/git-error?result=invalid_state");
			assertThat(log.getAll()).doesNotContain(state, code, cuenta.login());
		}
		assertThat(log.getAll()).doesNotContain(gitHub.secrets().toArray(String[]::new));
		assertThat(conexiones(escuela)).isZero();
	}

	@Test
	void ninguna_llamada_a_github_corre_con_una_transaccion_o_una_conexion_tomada() {
		TestOrganization escuela = organizations.create();
		Cuenta cuenta = cuenta();
		String state = state(pedirConexion(escuela));
		String code = gitHub.code(cuenta.admin(), cuenta.instalacion());
		Map<String, Boolean> libres = new LinkedHashMap<>();
		for (String ruta : List.of("/app/installations/", "/login/oauth/access_token", "/user/installations",
				"/user/memberships/")) {
			gitHub.before(ruta, () -> libres.put(ruta, sinConexionesTomadas()));
		}

		assertThat(callback(state, cuenta, code)).isEqualTo(FRONT + "/admin/git?result=connected");

		assertThat(libres).hasSize(4).containsValue(true).doesNotContainValue(false);
	}

	// --- Criterio 5 ---

	@Test
	void desconectar_la_apaga_y_con_contenido_solo_vuelve_la_misma_cuenta() {
		TestOrganization escuela = organizations.create();
		Cuenta cuenta = cuenta();
		assertThat(conectar(escuela, cuenta)).endsWith("result=connected");
		String pendiente = state(pedirConexion(escuela));

		desconectar(escuela);
		desconectar(escuela);

		assertThat(ver(escuela)).containsEntry("status", "DISABLED").containsEntry("accountLogin", cuenta.login());
		// Un enlace pedido antes de desconectar no la vuelve a prender.
		assertThat(callback(pendiente, cuenta, gitHub.code(cuenta.admin(), cuenta.instalacion())))
				.endsWith("result=invalid_state");

		// Sin contenido, otra cuenta vale.
		Cuenta segunda = cuenta();
		assertThat(conectar(escuela, segunda)).endsWith("result=connected");
		contenido(escuela);
		desconectar(escuela);
		Cuenta tercera = cuenta();
		assertThat(conectar(escuela, tercera)).isEqualTo(FRONT + "/admin/git?result=account_mismatch");
		assertThat(ver(escuela)).containsEntry("status", "DISABLED").containsEntry("accountLogin", segunda.login());

		// La misma cuenta, con otra instalación y otras mayúsculas.
		Cuenta reinstalada = new Cuenta(segunda.instalacion() + 1, segunda.login().toUpperCase());
		gitHub.installation(reinstalada.instalacion(), reinstalada.login(), "Organization");
		assertThat(conectar(escuela, reinstalada)).endsWith("result=connected");
		assertThat(ver(escuela)).containsEntry("status", "ACTIVE").containsEntry("accountLogin", reinstalada.login());
	}

	// --- Criterio 32 ---

	@Test
	void otra_organizacion_no_ve_ni_apaga_ni_anula_lo_de_esta() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		Cuenta cuenta = cuenta();
		assertThat(conectar(escuela, cuenta)).endsWith("result=connected");
		String pendiente = state(pedirConexion(escuela));

		assertThat(ver(otra)).containsEntry("status", "NONE").containsEntry("accountLogin", null);
		desconectar(otra);
		pedirConexion(otra);

		assertThat(ver(escuela)).containsEntry("status", "ACTIVE");
		assertThat(callback(pendiente, cuenta, gitHub.code(cuenta.admin(), cuenta.instalacion())))
				.endsWith("result=connected");
		assertThat(conexiones(otra)).isZero();
	}

	// --- Carreras ---

	/** El que llega segundo choca con el índice de un pendiente por organización, que espera a que el primero confirme. */
	@Test
	void dos_pedidos_a_la_vez_dejan_un_flujo_y_el_que_pierde_recibe_409() throws Exception {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);

		List<EntityExchangeResult<Map<String, Object>>> respuestas = trabando(
				() -> jdbc.update("INSERT INTO practical_git_install_flow (id, organization_id, state_hash,"
						+ " requested_by, expires_at) VALUES (?, ?, ?, ?, now() + interval '15 minutes')", UUID.randomUUID(),
						escuela.id(), sha256(UUID.randomUUID().toString()), UUID.randomUUID()),
				"practical_git_install_flow", () -> { }, List.of(() -> admin.post()
						.uri(BASE + "/github/connection-requests").exchange().expectBody(MAPA).returnResult()));

		assertThat(respuestas.getFirst().getStatus().value()).isEqualTo(409);
		assertThat(respuestas.getFirst().getResponseBody()).containsEntry("type", PROBLEM + "conflict");
		assertThat(pendientes(escuela)).isEqualTo(1);
	}

	@Test
	void el_mismo_state_dos_veces_a_la_vez_se_gasta_una_sola_vez() throws Exception {
		TestOrganization escuela = organizations.create();
		Cuenta cuenta = cuenta();
		String state = state(pedirConexion(escuela));
		String una = gitHub.code(cuenta.admin(), cuenta.instalacion());
		String otra = gitHub.code(cuenta.admin(), cuenta.instalacion());

		List<String> vueltas = trabando(() -> tomarFlujo(state), "practical_git_install_flow", () -> { },
				List.of(() -> callback(state, cuenta, una), () -> callback(state, cuenta, otra)));

		assertThat(vueltas).containsExactlyInAnyOrder(FRONT + "/admin/git?result=connected",
				FRONT + "/git-error?result=invalid_state");
	}

	/** La hora se toma después del bloqueo: el state vale al llegar y vence mientras el callback espera su fila. */
	@Test
	void un_state_que_vence_mientras_se_espera_su_fila_ya_no_vale() throws Exception {
		TestOrganization escuela = organizations.create();
		Cuenta cuenta = cuenta();
		String state = state(pedirConexion(escuela));
		String code = gitHub.code(cuenta.admin(), cuenta.instalacion());
		jdbc.update("UPDATE practical_git_install_flow SET expires_at = now() + interval '2 seconds'"
				+ " WHERE organization_id = ?", escuela.id());

		List<String> vueltas = trabando(() -> tomarFlujo(state), "practical_git_install_flow",
				() -> jdbc.execute("SELECT pg_sleep(GREATEST(0, EXTRACT(EPOCH FROM (SELECT expires_at"
						+ " FROM practical_git_install_flow WHERE organization_id = '" + escuela.id()
						+ "') - clock_timestamp())) + 0.2)"),
				List.of(() -> callback(state, cuenta, code)));

		assertThat(vueltas).containsExactly(FRONT + "/git-error?result=invalid_state");
		assertThat(conexiones(escuela)).isZero();
	}

	@Test
	void una_desconexion_que_entra_mientras_el_callback_espera_la_conexion_gana() throws Exception {
		TestOrganization escuela = organizations.create();
		Cuenta cuenta = cuenta();
		assertThat(conectar(escuela, cuenta)).endsWith("result=connected");
		String state = state(pedirConexion(escuela));
		String code = gitHub.code(cuenta.admin(), cuenta.instalacion());

		List<String> vueltas = trabando(() -> tomarConexion(escuela), "practical_git_connection",
				() -> jdbc.update("UPDATE practical_git_connection SET status = 'DISABLED', updated_at = clock_timestamp()"
						+ " WHERE organization_id = ?", escuela.id()),
				List.of(() -> callback(state, cuenta, code)));

		assertThat(vueltas).containsExactly(FRONT + "/git-error?result=invalid_state");
		assertThat(ver(escuela)).containsEntry("status", "DISABLED");
	}

	/** Sin el bloqueo, desconectar escribiría la fila entera con la cuenta que leyó antes. */
	@Test
	void desconectar_espera_a_quien_esta_cambiando_la_conexion_y_no_lo_pisa() throws Exception {
		TestOrganization escuela = organizations.create();
		assertThat(conectar(escuela, cuenta())).endsWith("result=connected");
		escuela.as(Role.ADMIN);

		trabando(() -> tomarConexion(escuela), "practical_git_connection",
				() -> jdbc.update("UPDATE practical_git_connection SET account_login = 'gh-nueva' WHERE organization_id = ?",
						escuela.id()),
				List.of(() -> {
					desconectar(escuela);
					return "";
				}));

		assertThat(ver(escuela)).containsEntry("status", "DISABLED").containsEntry("accountLogin", "gh-nueva");
	}

	/** El callback de antes, demorado en GitHub, no pisa la conexión que se hizo mientras tanto. */
	@Test
	void una_conexion_hecha_mientras_otra_hablaba_con_github_no_se_pisa() {
		TestOrganization escuela = organizations.create();
		Cuenta vieja = cuenta();
		Cuenta nueva = cuenta();
		String state = state(pedirConexion(escuela));
		AtomicReference<String> mientras = new AtomicReference<>();
		gitHub.before("/app/installations/" + vieja.instalacion(), () -> mientras.set(conectar(escuela, nueva)));

		String vuelta = callback(state, vieja, gitHub.code(vieja.admin(), vieja.instalacion()));

		assertThat(mientras.get()).endsWith("result=connected");
		assertThat(vuelta).endsWith("result=invalid_state");
		assertThat(ver(escuela)).containsEntry("accountLogin", nueva.login());
	}

	/** El bloqueo relee: Hibernate devolvería la instancia ya cargada, con lo que tenía antes de esperar. */
	@Test
	void los_bloqueos_releen_el_flujo_y_la_conexion_aunque_ya_esten_cargados() {
		TestOrganization escuela = organizations.create();
		assertThat(conectar(escuela, cuenta())).endsWith("result=connected");
		String hash = sha256(state(pedirConexion(escuela)));
		ExecutorService otro = Executors.newSingleThreadExecutor();
		try {
			TenantScope.run(escuela.id(), () -> new TransactionTemplate(transactions).executeWithoutResult(tx -> {
				// Cargados sin bloqueo, cambian en otra transacción y después se bloquean.
				GitInstallFlow flujo = installFlows.findByOrganizationIdAndConsumedAtIsNull(escuela.id()).getFirst();
				GitConnection conexion = gitConnections.findFirstBy().orElseThrow();
				esperar(otro.submit(() -> {
					jdbc.update("UPDATE practical_git_install_flow SET consumed_at = now() WHERE state_hash = ?", hash);
					jdbc.update("UPDATE practical_git_connection SET status = 'DISABLED' WHERE organization_id = ?",
							escuela.id());
				}));

				assertThat(locks.lockInstallFlow(hash).orElseThrow()).isSameAs(flujo);
				assertThat(flujo.consumedAt()).isNotNull();
				assertThat(locks.lockConnection().orElseThrow()).isSameAs(conexion);
				assertThat(conexion.isActive()).isFalse();
			}));
		} finally {
			otro.shutdownNow();
		}
	}

	private static void esperar(Future<?> tarea) {
		try {
			tarea.get(10, TimeUnit.SECONDS);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private void tomarFlujo(String state) {
		jdbc.queryForList("SELECT id FROM practical_git_install_flow WHERE state_hash = ? FOR UPDATE", sha256(state));
	}

	private void tomarConexion(TestOrganization escuela) {
		jdbc.queryForList("SELECT id FROM practical_git_connection WHERE organization_id = ? FOR UPDATE", escuela.id());
	}

	/**
	 * Corre {@code tomar} en una transacción del test, larga los pedidos, espera a que todos estén trabados en la
	 * tabla, corre {@code cambio} en la misma transacción y suelta.
	 */
	private <T> List<T> trabando(Runnable tomar, String tabla, Runnable cambio, List<Callable<T>> pedidos)
			throws Exception {
		ExecutorService hilos = Executors.newFixedThreadPool(pedidos.size());
		try {
			List<Future<T>> enCurso = new ArrayList<>();
			new TransactionTemplate(transactions).executeWithoutResult(tx -> {
				tomar.run();
				pedidos.forEach(pedido -> enCurso.add(hilos.submit(pedido)));
				long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
				while (esperando(tabla) < pedidos.size() && System.nanoTime() < limite) {
					pausa();
				}
				assertThat(esperando(tabla)).as("los pedidos esperan en " + tabla).isEqualTo(pedidos.size());
				cambio.run();
			});
			List<T> respuestas = new ArrayList<>();
			for (Future<T> pedido : enCurso) {
				respuestas.add(pedido.get(20, TimeUnit.SECONDS));
			}
			return respuestas;
		} finally {
			hilos.shutdownNow();
		}
	}

	/** Desde otra conexión: dentro de una transacción PostgreSQL congela lo que muestra de la actividad. */
	private int esperando(String tabla) {
		try (var conexion = dataSource.getConnection();
				var consulta = conexion.prepareStatement("SELECT count(*) FROM pg_stat_activity WHERE datname ="
						+ " current_database() AND wait_event_type = 'Lock' AND query ILIKE ?")) {
			consulta.setString(1, "%" + tabla + "%");
			try (var filas = consulta.executeQuery()) {
				filas.next();
				return filas.getInt(1);
			}
		} catch (SQLException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Si en algún momento del próximo segundo el pool no tiene ninguna conexión prestada. */
	private boolean sinConexionesTomadas() {
		try {
			var pool = dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean();
			long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
			while (System.nanoTime() < limite) {
				if (pool.getActiveConnections() == 0) {
					return true;
				}
				pausa();
			}
			return false;
		} catch (SQLException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void pausa() {
		try {
			Thread.sleep(20);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private Map<String, Object> pedirConexion(TestOrganization escuela) {
		return escuela.as(Role.ADMIN).post().uri(BASE + "/github/connection-requests").exchange()
				.expectStatus().isOk().expectBody(MAPA).returnResult().getResponseBody();
	}

	private static String state(Map<String, Object> pedido) {
		String url = (String) pedido.get("installUrl");
		return URLDecoder.decode(url.substring(url.indexOf("state=") + "state=".length()), StandardCharsets.UTF_8);
	}

	/** El callback como lo llama el navegador al volver de GitHub: sin sesión y sin seguir la redirección. */
	private HttpResponse<String> llamarCallback(String state, String instalacion, String code) {
		Map<String, String> parametros = new LinkedHashMap<>();
		parametros.put("installation_id", instalacion);
		parametros.put("setup_action", "install");
		parametros.put("state", state);
		parametros.put("code", code);
		StringBuilder url = new StringBuilder("http://localhost:" + port + BASE + "/github/callback?");
		parametros.forEach((nombre, valor) -> {
			if (valor != null) {
				url.append(nombre).append('=').append(URLEncoder.encode(valor, StandardCharsets.UTF_8))
						.append('&');
			}
		});
		try {
			return SIN_SEGUIR.send(HttpRequest.newBuilder(URI.create(url.toString())).GET().build(),
					HttpResponse.BodyHandlers.ofString());
		} catch (IOException e) {
			throw new IllegalStateException(e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	/** @return a dónde redirige */
	private String callback(String state, Cuenta cuenta, String code) {
		HttpResponse<String> respuesta = llamarCallback(state, String.valueOf(cuenta.instalacion()), code);
		assertThat(respuesta.statusCode()).isEqualTo(302);
		return respuesta.headers().firstValue("Location").orElseThrow();
	}

	/** Pide un flujo y vuelve con esa instalación y ese code. */
	private String intentar(TestOrganization escuela, String instalacion, String code) {
		return llamarCallback(state(pedirConexion(escuela)), instalacion, code).headers().firstValue("Location")
				.orElseThrow();
	}

	/** Conecta, como quien administra esa cuenta. */
	private String conectar(TestOrganization escuela, Cuenta cuenta) {
		return callback(state(pedirConexion(escuela)), cuenta, gitHub.code(cuenta.admin(), cuenta.instalacion()));
	}

	private Map<String, Object> ver(TestOrganization escuela) {
		return escuela.as(Role.ADMIN).get().uri(BASE + "/connection").exchange().expectStatus().isOk()
				.expectBody(MAPA).returnResult().getResponseBody();
	}

	private void desconectar(TestOrganization escuela) {
		escuela.as(Role.ADMIN).delete().uri(BASE + "/connection").exchange().expectStatus().isNoContent();
	}

	private int conexiones(TestOrganization escuela) {
		return jdbc.queryForObject("SELECT count(*) FROM practical_git_connection WHERE organization_id = ?",
				Integer.class, escuela.id());
	}

	private int pendientes(TestOrganization escuela) {
		return jdbc.queryForObject("SELECT count(*) FROM practical_git_install_flow WHERE organization_id = ?"
				+ " AND consumed_at IS NULL", Integer.class, escuela.id());
	}

	/** Contenido práctico de la organización: todavía no hay API (T6). */
	private void contenido(TestOrganization escuela) {
		jdbc.update("INSERT INTO practical_content (id, organization_id, challenge_id, template_owner, template_name,"
				+ " profile, suites, updated_by, updated_at) VALUES (?, ?, ?, 'gh-x', 'plantilla', 'java21-junit',"
				+ " '[]'::jsonb, ?, now())", UUID.randomUUID(), escuela.id(), UUID.randomUUID(), UUID.randomUUID());
	}

	private static String sha256(String texto) {
		try {
			return HexFormat.of().formatHex(
					MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
