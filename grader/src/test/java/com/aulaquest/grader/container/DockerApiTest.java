package com.aulaquest.grader.container;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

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
