package com.aulaquest.practical.infrastructure.github;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.stream.Stream;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.aulaquest.practical.domain.port.GitHost;
import com.aulaquest.practical.domain.port.GitHost.Branch;
import com.aulaquest.practical.domain.port.GitHost.FileContent;
import com.aulaquest.practical.domain.port.GitHostException;
import com.aulaquest.practical.domain.port.GitHostException.Reason;
import com.aulaquest.practical.domain.port.GitRepository;
import com.aulaquest.testsupport.FakeGitHub;
import com.aulaquest.testsupport.FakeGitHub.Request;
import com.aulaquest.testsupport.FakeGitHub.TokenRequest;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import static com.aulaquest.practical.infrastructure.github.GitHubDePrueba.ALUMNO;
import static com.aulaquest.practical.infrastructure.github.GitHubDePrueba.INSTALACION;
import static com.aulaquest.practical.infrastructure.github.GitHubDePrueba.PLANTILLA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.params.provider.Arguments.argumentSet;

/** Los tokens, las redirecciones, los topes y los errores del adaptador (criterios 27 a 30). */
@Timeout(60)
class GitHubGitHostTest {

	private static final Map<String, String> LEER = Map.of("contents", "read");
	private static final Map<String, String> ESCRIBIR = Map.of("contents", "write");
	private static final List<FileContent> UN_ARCHIVO = List.of(archivo("Main.java", "class Main {}"));

	private GitHubDePrueba prueba = new GitHubDePrueba().conPlantilla();
	private FakeGitHub gitHub = prueba.gitHub;
	private GitHost host = prueba.host;

	@AfterEach
	void cerrar() {
		prueba.close();
	}

	private void conTiempoLimite(String timeout) {
		prueba.close();
		prueba = new GitHubDePrueba(Map.of("timeout", timeout)).conPlantilla();
		gitHub = prueba.gitHub;
		host = prueba.host;
	}

	private static FileContent archivo(String ruta, String contenido) {
		return new FileContent(ruta, contenido.getBytes(StandardCharsets.UTF_8), false);
	}

	private static void falla(Reason motivo, ThrowingCallable operacion) {
		assertThatThrownBy(operacion).isInstanceOfSatisfying(GitHostException.class,
				e -> assertThat(e.reason()).isEqualTo(motivo));
	}

	// --- Criterio 27: un repositorio y el permiso mínimo ---

	@Test
	void cada_lectura_pide_un_token_de_lectura_de_ese_repositorio() throws IOException {
		String main = prueba.punta("main");
		List<ThrowingCallable> lecturas = List.of(
				() -> host.repository(PLANTILLA),
				() -> host.branchHead(PLANTILLA, Branch.TESTS),
				() -> host.tree(PLANTILLA, main),
				() -> host.blob(PLANTILLA, host.tree(PLANTILLA, main).files().getFirst().blobSha()),
				() -> host.tarball(PLANTILLA, main).close());
		for (ThrowingCallable lectura : lecturas) {
			int antes = gitHub.tokenRequests().size();
			assertThat(catchThrowable(lectura)).isNull();
			assertThat(gitHub.tokenRequests().subList(antes, gitHub.tokenRequests().size()))
					.containsExactly(new TokenRequest(INSTALACION, List.of("plantilla"), LEER));
			prueba.reloj.pasan(Duration.ofHours(1));
		}
	}

	@Test
	void crear_pide_administrar_sin_repositorios_y_guardar_pide_escribir_en_ese() {
		assertThat(host.createPrivateRepository(ALUMNO)).isTrue();
		String inicial = host.initialCommit(ALUMNO, UN_ARCHIVO);
		host.commit(ALUMNO, inicial, UN_ARCHIVO, List.of("no-esta.txt"));

		assertThat(gitHub.tokenRequests()).containsExactly(
				new TokenRequest(INSTALACION, List.of(), Map.of("administration", "write")),
				new TokenRequest(INSTALACION, List.of("aq-1"), ESCRIBIR));
	}

	@Test
	void la_instalacion_se_mira_con_la_app_y_no_con_un_token() {
		assertThat(host.installation(INSTALACION)).contains(new GitHost.Installation("escuela", true));

		assertThat(gitHub.tokenRequests()).isEmpty();
	}

	// --- Criterio 28: la caché ---

	@Test
	void dos_operaciones_usan_un_solo_token_hasta_60_segundos_antes_de_vencer() {
		host.repository(PLANTILLA);
		prueba.reloj.pasan(Duration.ofMinutes(59).minusMillis(1));
		host.branchHead(PLANTILLA, Branch.MAIN);
		assertThat(gitHub.tokenRequests()).hasSize(1);

		prueba.reloj.pasan(Duration.ofMillis(1));
		host.branchHead(PLANTILLA, Branch.MAIN);
		assertThat(gitHub.tokenRequests()).hasSize(2);
	}

	@Test
	void un_token_no_sirve_para_otro_repositorio_ni_otro_permiso_ni_otra_instalacion() {
		gitHub.repository("escuela/aq-1", "private", false);
		gitHub.commit("escuela/aq-1", "main", Map.of("a", "a"));
		gitHub.installation(78, "otra-escuela", "Organization");
		gitHub.repository("otra-escuela/plantilla", "private", true);

		host.repository(PLANTILLA);
		host.repository(ALUMNO);
		host.repository(new GitRepository(78, "otra-escuela", "plantilla"));
		host.commit(ALUMNO, gitHub.head("escuela/aq-1", "main").sha(), UN_ARCHIVO, List.of());

		assertThat(gitHub.tokenRequests()).containsExactly(
				new TokenRequest(INSTALACION, List.of("plantilla"), LEER),
				new TokenRequest(INSTALACION, List.of("aq-1"), LEER),
				new TokenRequest(78, List.of("plantilla"), LEER),
				new TokenRequest(INSTALACION, List.of("aq-1"), ESCRIBIR));
	}

	/** Muchas vueltas, cada una con el token recién vencido: la ventana de la carrera es muy corta. */
	@Test
	void muchos_hilos_a_la_vez_piden_un_solo_token() throws Exception {
		int vueltas = 200;
		CyclicBarrier largada = new CyclicBarrier(8, () -> prueba.reloj.pasan(Duration.ofHours(1)));
		assertThat(aLaVez(8, () -> {
			for (int i = 0; i < vueltas; i++) {
				largada.await();
				host.repository(PLANTILLA);
			}
		})).allSatisfy(error -> assertThat(error).isNull());

		assertThat(gitHub.tokenRequests()).hasSize(vueltas);
	}

	@Test
	void si_el_pedido_falla_les_falla_a_todos_y_no_queda_guardado() throws Exception {
		gitHub.failing("/access_tokens", 500);
		assertThat(aLaVez(16, () -> host.repository(PLANTILLA))).allSatisfy(error -> assertThat(error)
				.isInstanceOfSatisfying(GitHostException.class, e -> assertThat(e.reason()).isEqualTo(Reason.UNAVAILABLE)));

		gitHub.heal();
		assertThat(host.repository(PLANTILLA)).isPresent();
	}

	@Test
	void el_que_espera_un_token_no_frena_al_que_usa_otro_repositorio() throws Exception {
		gitHub.repository("escuela/aq-1", "private", false);
		CountDownLatch pidiendo = new CountDownLatch(1);
		CountDownLatch seguir = new CountDownLatch(1);
		gitHub.before("/access_tokens", () -> {
			pidiendo.countDown();
			esperar(seguir);
		});
		try (ExecutorService hilo = Executors.newSingleThreadExecutor()) {
			Future<?> demorado = hilo.submit(() -> host.repository(PLANTILLA));
			esperar(pidiendo);

			assertThat(host.repository(ALUMNO)).isPresent();
			assertThat(demorado).isNotDone();

			seguir.countDown();
			demorado.get();
		}
	}

	@Test
	void un_token_que_github_deja_de_aceptar_no_se_vuelve_a_usar() {
		host.repository(PLANTILLA);
		gitHub.revokeTokens();

		falla(Reason.UNAVAILABLE, () -> host.repository(PLANTILLA));
		assertThat(host.repository(PLANTILLA)).isPresent();
	}

	private static void esperar(CountDownLatch senial) {
		try {
			senial.await();
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	private static List<Throwable> aLaVez(int cuantos, ThrowingCallable operacion) throws Exception {
		CountDownLatch salida = new CountDownLatch(1);
		List<Throwable> errores = new ArrayList<>();
		try (ExecutorService hilos = Executors.newFixedThreadPool(cuantos)) {
			List<Future<Throwable>> resultados = new ArrayList<>();
			for (int i = 0; i < cuantos; i++) {
				resultados.add(hilos.submit(() -> {
					salida.await();
					return catchThrowable(operacion);
				}));
			}
			salida.countDown();
			for (Future<Throwable> resultado : resultados) {
				errores.add(resultado.get());
			}
		}
		return errores;
	}

	// --- Criterio 29: las redirecciones ---

	@Test
	void la_descarga_se_sigue_a_un_host_de_la_lista_sin_authorization() throws IOException {
		byte[] descarga = host.tarball(PLANTILLA, prueba.punta("tests")).readAllBytes();

		assertThat(descarga).startsWith(0x1f, 0x8b);
		assertThat(gitHub.requestsTo("/tarball/")).extracting(Request::authorization).doesNotContainNull();
		assertThat(gitHub.requestsTo("/codeload/")).hasSize(1).extracting(Request::authorization).containsOnlyNulls();
	}

	/** El mismo servidor con otro nombre: si la siguiera, llegaría y quedaría anotada. */
	@Test
	void a_un_host_fuera_de_la_lista_no_se_sigue() {
		gitHub.redirectDownloadsTo(gitHub.url().replace("localhost", "127.0.0.1") + "/codeload/escuela/plantilla/x?token={token}");

		falla(Reason.UNAVAILABLE, () -> host.tarball(PLANTILLA, prueba.punta("main")));

		assertThat(gitHub.requestsTo("/codeload/")).isEmpty();
	}

	@Test
	void la_segunda_redireccion_no_se_sigue_ni_dentro_de_la_lista() {
		String otra = gitHub.url() + "/otra";
		gitHub.fault("/codeload/", pedido -> {
			pedido.getResponseHeaders().add("Location", otra);
			pedido.sendResponseHeaders(302, -1);
		});

		falla(Reason.UNAVAILABLE, () -> host.tarball(PLANTILLA, prueba.punta("main")));

		assertThat(gitHub.requestsTo("/otra")).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(ints = {301, 302, 307, 308})
	void ningun_otro_pedido_sigue_una_redireccion(int status) {
		String otra = gitHub.url() + "/otra";
		gitHub.fault("/git/ref/heads/main", pedido -> {
			pedido.getResponseHeaders().add("Location", otra);
			pedido.sendResponseHeaders(status, -1);
		});

		assertThatThrownBy(() -> host.branchHead(PLANTILLA, Branch.MAIN)).isInstanceOf(GitHostException.class);

		assertThat(gitHub.requestsTo("/otra")).isEmpty();
	}

	// --- Criterio 30: caído, lento, demasiado grande ---

	@ParameterizedTest
	@ValueSource(ints = {500, 502, 503, 403, 429})
	void una_falla_de_github_es_no_disponible(int status) {
		gitHub.failing("/repos/", status);

		falla(Reason.UNAVAILABLE, () -> host.repository(PLANTILLA));
	}

	@Test
	void caido_es_no_disponible() {
		gitHub.close();

		falla(Reason.UNAVAILABLE, () -> host.repository(PLANTILLA));
	}

	@Test
	@Timeout(10)
	void si_no_contesta_a_tiempo_es_no_disponible() {
		conTiempoLimite("300ms");
		gitHub.slowToAnswer("/repos/");

		falla(Reason.UNAVAILABLE, () -> host.repository(PLANTILLA));
	}

	/** Los encabezados llegan enseguida: el tiempo tiene que contar también mientras se lee el cuerpo. */
	@ParameterizedTest
	@ValueSource(strings = {"/repos/", "/access_tokens", "/codeload/"})
	@Timeout(10)
	void si_el_cuerpo_no_termina_a_tiempo_es_no_disponible(String cual) {
		conTiempoLimite("300ms");
		gitHub.slowBody(cual);

		falla(Reason.UNAVAILABLE, () -> {
			host.repository(PLANTILLA);
			host.tarball(PLANTILLA, prueba.punta("main"));
		});
	}

	@Test
	void una_respuesta_sin_fin_se_corta_en_el_tope() {
		gitHub.fault("/repos/", pedido -> {
			pedido.sendResponseHeaders(200, 0);
			byte[] pedazo = new byte[64 * 1024];
			while (true) {
				pedido.getResponseBody().write(pedazo);
			}
		});

		falla(Reason.UNAVAILABLE, () -> host.repository(PLANTILLA));
	}

	@Test
	void un_archivo_de_1_mib_justo_entra_y_uno_de_un_byte_mas_no() {
		String sha = "a".repeat(40);
		gitHub.answering("/git/blobs/", 200, new byte[1024 * 1024]);
		assertThat(host.blob(PLANTILLA, sha)).hasSize(1024 * 1024);

		gitHub.answering("/git/blobs/", 200, new byte[1024 * 1024 + 1]);
		falla(Reason.UNAVAILABLE, () -> host.blob(PLANTILLA, sha));
	}

	@Test
	void una_descarga_que_pasa_del_tope_da_lo_que_entro_y_despues_falla() throws IOException {
		String main = prueba.punta("main");
		gitHub.answering("/codeload/", 200, new byte[GitHubGitHost.MAX_TARBALL_BYTES]);
		assertThat(host.tarball(PLANTILLA, main).readAllBytes()).hasSize(GitHubGitHost.MAX_TARBALL_BYTES);

		gitHub.answering("/codeload/", 200, new byte[GitHubGitHost.MAX_TARBALL_BYTES + 1]);
		var descarga = host.tarball(PLANTILLA, main);
		assertThat(descarga.readNBytes(GitHubGitHost.MAX_TARBALL_BYTES)).hasSize(GitHubGitHost.MAX_TARBALL_BYTES);
		assertThatThrownBy(descarga::read).isInstanceOf(IOException.class);
		assertThatThrownBy(() -> host.tarball(PLANTILLA, main).readAllBytes()).isInstanceOf(IOException.class);
	}

	// --- Ningún secreto en los errores ni en el log ---

	private static Arguments forma(String nombre, Consumer<FakeGitHub> preparar, Consumer<GitHost> operacion) {
		return argumentSet(nombre, preparar, operacion);
	}

	private static byte[] json(String texto) {
		return texto.getBytes(StandardCharsets.UTF_8);
	}

	static Stream<Arguments> formas_de_filtrar_un_secreto() {
		String sha = "a".repeat(40);
		Consumer<GitHost> leer = host -> host.repository(PLANTILLA);
		Consumer<GitHost> bajar = host -> {
			try {
				host.tarball(PLANTILLA, sha).readAllBytes();
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
		};
		Consumer<GitHost> canjear = host -> host.userCanSeeInstallation("un-code", INSTALACION);
		return Stream.of(
				forma("401 con el token en el cuerpo", gitHub -> gitHub.failing("/repos/", 401), leer),
				forma("500 con el token en el cuerpo", gitHub -> gitHub.failing("/repos/", 500), leer),
				forma("500 al pedir el token, con el JWT", gitHub -> gitHub.failing("/access_tokens", 500), leer),
				forma("500 al mirar la instalación, con el JWT",
						gitHub -> gitHub.failing("/app/installations", 500), host -> host.installation(INSTALACION)),
				forma("500 al canjear, con el client secret",
						gitHub -> gitHub.failing("/login/oauth", 500), canjear),
				forma("el canje da un error que es un secreto", gitHub -> gitHub.answering("/login/oauth", 200,
						json("{\"error\": \"" + gitHub.secret("ghu_enElError") + "\"}")), canjear),
				forma("el token de usuario viene en otro campo", gitHub -> gitHub.answering("/login/oauth", 200,
						json("{\"access_token\": {\"valor\": \"" + gitHub.secret("ghu_enOtroCampo") + "\"}}")), canjear),
				forma("el cuerpo no es JSON y empieza con el token", gitHub -> gitHub.answering("/access_tokens", 201,
						json(gitHub.secret("ghs_sinComillas"))), leer),
				forma("el JSON del token está cortado", gitHub -> gitHub.answering("/access_tokens", 201,
						json("{\"token\": \"" + gitHub.secret("ghs_cortadoAlMedio"))), leer),
				forma("el token trae un salto de línea", gitHub -> gitHub.answering("/access_tokens", 201,
						json("{\"token\": \"" + gitHub.secret("ghs_conSalto") + "\\nX: 1\", \"expires_at\": \"2026-12-21T16:00:00Z\"}")),
						leer),
				forma("el vencimiento es el token", gitHub -> gitHub.answering("/access_tokens", 201,
						json("{\"token\": \"x\", \"expires_at\": \"" + gitHub.secret("ghs_enElVencimiento") + "\"}")), leer),
				forma("un id de Git es el token", gitHub -> gitHub.answering("/git/ref/", 200,
						json("{\"object\": {\"sha\": \"" + gitHub.secret("ghs_enUnSha") + "\"}}")),
						host -> host.branchHead(PLANTILLA, Branch.MAIN)),
				forma("redirige fuera de la lista con el token en la dirección",
						gitHub -> gitHub.redirectDownloadsTo("https://otro.test/x?token={token}"), bajar),
				forma("redirige a algo que no es una dirección, con el token",
						gitHub -> gitHub.redirectDownloadsTo("https://otro test/{token}"), bajar),
				forma("la descarga falla con el token en el cuerpo y en la dirección",
						gitHub -> gitHub.failing("/codeload/", 500), bajar),
				forma("la descarga no conecta y el token está en la dirección",
						gitHub -> gitHub.redirectDownloadsTo("http://localhost:1/x?token={token}"), bajar),
				forma("se corta a la mitad del cuerpo", gitHub -> gitHub.fault("/repos/", pedido -> {
					pedido.sendResponseHeaders(200, 1000);
					pedido.getResponseBody().write(json(pedido.getRequestHeaders().getFirst("Authorization")));
					pedido.getResponseBody().flush();
					throw new IOException("cortado a propósito");
				}), leer));
	}

	/** Si la operación que venció el margen quedara anotada sin completarse, todo pedido de token siguiente fallaría. */
	@Test
	void un_vencimiento_absurdo_no_traba_la_cache() {
		gitHub.repository("escuela/aq-1", "private", false);
		gitHub.announcingExpiry(Instant.MIN);
		assertThat(host.repository(PLANTILLA)).isPresent();
		gitHub.announcingExpiry(null);

		assertThat(host.repository(ALUMNO)).isPresent();
		assertThat(host.repository(PLANTILLA)).isPresent();
		// El que ya nació vencido no se reusa: el de la plantilla se pide de nuevo.
		assertThat(gitHub.tokenRequests()).hasSize(3);
	}

	/** El error del cliente HTTP cita lo que no entendió de la respuesta: al log va solo su clase. */
	@Test
	void el_log_no_muestra_el_mensaje_de_la_causa() throws Exception {
		String secreto = "ghs_en_el_mensaje_de_la_causa";
		try (ServerSocket roto = new ServerSocket(0, 0, InetAddress.getLoopbackAddress());
				ExecutorService hilo = Executors.newSingleThreadExecutor()) {
			hilo.submit(() -> {
				try (Socket pedido = roto.accept()) {
					pedido.getInputStream().read(new byte[8192]);
					pedido.getOutputStream().write((secreto + " no es una respuesta\r\n\r\n").getBytes(StandardCharsets.UTF_8));
					pedido.getOutputStream().flush();
				}
				return null;
			});
			prueba.close();
			prueba = new GitHubDePrueba(Map.of("api-url", "http://localhost:" + roto.getLocalPort()));
			Logger logger = (Logger) LoggerFactory.getLogger("com.aulaquest.practical.infrastructure.github");
			ListAppender<ILoggingEvent> log = new ListAppender<>();
			log.start();
			logger.addAppender(log);
			try {
				falla(Reason.UNAVAILABLE, () -> prueba.host.repository(PLANTILLA));
			} finally {
				logger.detachAppender(log);
			}

			// Solo las de este hilo: otros tests corren a la vez y escriben en el mismo logger.
			String esteHilo = Thread.currentThread().getName();
			assertThat(log.list).filteredOn(linea -> linea.getThreadName().equals(esteHilo)).singleElement().satisfies(linea -> {
				assertThat(linea.getFormattedMessage()).contains("no se pudo hacer el pedido")
						.doesNotContain(secreto.substring(0, 12));
				assertThat(linea.getThrowableProxy()).isNull();
			});
		}
	}

	@ParameterizedTest
	@MethodSource("formas_de_filtrar_un_secreto")
	void ningun_secreto_sale_en_el_error_ni_en_el_log(Consumer<FakeGitHub> preparar, Consumer<GitHost> operacion) {
		preparar.accept(gitHub);
		Logger logger = (Logger) LoggerFactory.getLogger("com.aulaquest.practical.infrastructure.github");
		ListAppender<ILoggingEvent> log = new ListAppender<>();
		log.start();
		logger.setLevel(Level.TRACE);
		logger.addAppender(log);
		Throwable error;
		try {
			error = catchThrowable(() -> operacion.accept(host));
		} finally {
			logger.detachAppender(log);
			logger.setLevel(null);
		}

		assertThat(error).isInstanceOf(GitHostException.class).hasNoCause().hasNoSuppressedExceptions();
		StringWriter visto = new StringWriter();
		error.printStackTrace(new PrintWriter(visto, true));
		log.list.forEach(linea -> visto.append(linea.getFormattedMessage()).append('\n')
				.append(linea.getThrowableProxy() == null ? "" : ThrowableProxyUtil.asString(linea.getThrowableProxy())));
		assertThat(log.list).isNotEmpty();
		// También un pedazo: un error de JSON muestra el principio de lo que no entendió.
		assertThat(gitHub.secrets()).isNotEmpty().allSatisfy(secreto -> assertThat(visto.toString())
				.doesNotContain(secreto.substring(0, Math.min(12, secreto.length()))));
	}
}
