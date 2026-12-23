package com.aulaquest.grader.container;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.github.dockerjava.transport.DockerHttpClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class DockerApiTest {

	@Test
	void sin_docker_host_usa_el_socket_local_del_sistema() throws Exception {
		assertThat(DockerApi.socket(null, "Linux")).isEqualTo(URI.create("unix:///var/run/docker.sock"));
		assertThat(DockerApi.socket("", "Windows 11")).isEqualTo(URI.create("npipe:////./pipe/docker_engine"));
		assertThat(DockerApi.socket("unix:///run/user/1000/docker.sock", "Linux").getPath())
				.isEqualTo("/run/user/1000/docker.sock");
	}

	@Test
	void solo_un_socket_de_esta_maquina() {
		for (String host : List.of("tcp://192.0.2.10:2375", "tcp://localhost:2375", "http://localhost:2375",
				"https://docker.example", "ssh://docker.example", "fd://", "unix://docker.example/run/docker.sock",
				"npipe:////docker-example/pipe/docker_engine", "/var/run/docker.sock")) {
			assertThatExceptionOfType(ContainerException.class).as(host)
					.isThrownBy(() -> DockerApi.socket(host, "Linux"));
		}
	}

	@Test
	void un_docker_host_mal_escrito_es_el_error_previsto() {
		for (String host : List.of("unix:///var/run/docker.sock ", "unix:///mi carpeta/docker.sock",
				"unix:///var/run/%zz", "unix:///var/run/docker.sock\n")) {
			assertThatExceptionOfType(ContainerException.class).as(host)
					.isThrownBy(() -> DockerApi.socket(host, "Linux"))
					.withMessageContaining("DOCKER_HOST tiene que ser un socket local");
		}
	}

	@Test
	void cada_pedido_lleva_su_propio_cliente() throws Exception {
		DockerApi docker = DockerApi.connect(name -> null);

		try (DockerHttpClient one = docker.clients.get(); DockerHttpClient other = docker.clients.get()) {
			assertThat(one).isNotSameAs(other);
		}
	}

	/**
	 * El transporte de verdad contra un demonio que se calla. Va por TCP en la propia máquina porque un test no puede
	 * abrir una tubería de Windows; el worker no acepta TCP.
	 */
	@Test
	@Timeout(30)
	void los_pedidos_vencidos_no_gastan_conexiones_ni_dejan_hilos() throws Exception {
		try (SilentDocker daemon = new SilentDocker()) {
			URI host = URI.create("tcp://localhost:" + daemon.port());
			// Un primer pedido con el plazo de verdad carga las clases del transporte: en frío tarda más que los 200 ms de
			// abajo, y un cliente cerrado antes de abrir su conexión no la corta.
			daemon.answer(true);
			new DockerApi(() -> DockerApi.client(host)).start("x");
			daemon.answer(false);
			DockerApi docker = new DockerApi(() -> DockerApi.client(host), Duration.ofMillis(200));
			for (int i = 0; i < 25; i++) {
				assertThatExceptionOfType(ContainerException.class).isThrownBy(() -> docker.start("x"))
						.withMessageContaining("no contestó a tiempo");
			}

			// Con el plazo de verdad: en una máquina lenta, 200 ms pueden no alcanzar para una respuesta que sí llega.
			daemon.answer(true);
			new DockerApi(docker.clients).start("x");

			long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
			while (requestThreads() > 0 && System.nanoTime() < deadline) {
				Thread.sleep(20);
			}
			assertThat(requestThreads()).isZero();
		}
	}

	private static long requestThreads() {
		return Thread.getAllStackTraces().keySet().stream()
				.filter(thread -> thread.getName().equals("docker-start")).count();
	}

	/** Acepta todo y no contesta hasta que se le diga. */
	private static final class SilentDocker implements AutoCloseable {

		private final ServerSocket server = new ServerSocket(0, 50, InetAddress.getByName("localhost"));
		private final List<Socket> open = new CopyOnWriteArrayList<>();
		private volatile boolean silent = true;

		SilentDocker() throws IOException {
			Thread.ofPlatform().daemon().start(this::accept);
		}

		int port() {
			return server.getLocalPort();
		}

		void answer(boolean answering) {
			silent = !answering;
		}

		private void accept() {
			try {
				while (true) {
					Socket socket = server.accept();
					open.add(socket);
					if (!silent) {
						socket.getInputStream().read(new byte[4096]);
						socket.getOutputStream().write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n"
								.getBytes(StandardCharsets.US_ASCII));
						socket.close();
					}
				}
			} catch (IOException e) {
				// se cerró el servidor
			}
		}

		@Override
		public void close() throws IOException {
			server.close();
			for (Socket socket : open) {
				socket.close();
			}
		}
	}

	@Test
	void la_cola_guarda_lo_ultimo_sin_empezar_en_medio_de_un_caracter() {
		TailBuffer tail = new TailBuffer(4);
		append(tail, "ab");
		assertThat(tail.truncated()).isFalse();
		append(tail, "cd");
		assertThat(tail.text()).isEqualTo("abcd");
		assertThat(tail.truncated()).isFalse();
		append(tail, "ñe");
		assertThat(tail.text()).isEqualTo("dñe");
		assertThat(tail.truncated()).isTrue();
		append(tail, "fg");
		assertThat(tail.text()).as("quedó media ñ al principio").isEqualTo("efg");
		append(tail, "0123456");
		assertThat(tail.text()).isEqualTo("3456");
	}

	private static void append(TailBuffer tail, String text) {
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		tail.append(bytes, bytes.length);
	}
}
