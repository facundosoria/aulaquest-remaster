package com.aulaquest.grader.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class GraderConfigTest {

	@TempDir
	Path dir;

	private GraderConfig load(Map<String, String> values) throws IOException, ConfigException {
		return GraderConfig.load(Configs.write(dir, values), name -> Configs.TOKEN);
	}

	private void rejected(Map<String, String> values, String message) {
		assertThatThrownBy(() -> load(values)).isInstanceOf(ConfigException.class).hasMessageContaining(message);
	}

	@Test
	void una_configuracion_valida_se_lee_entera() throws Exception {
		GraderConfig config = load(Configs.valid());

		assertThat(config.monolithUrl()).hasToString("https://aulaquest.example");
		assertThat(config.workerId()).isEqualTo("grader-1");
		assertThat(config.token().authorization()).isEqualTo("Bearer " + Configs.TOKEN);
		assertThat(config.profiles()).containsOnly(Map.entry(Profile.JAVA21_JUNIT,
				new ProfileSettings(Configs.IMAGE, 2, 512, 1024, 120)));
	}

	@ParameterizedTest
	@ValueSource(strings = { "registry.example/runner", "registry.example/runner:latest",
			"registry.example/runner@sha256:abc", "registry.example/runner@sha512:", "@sha256:",
			"Registry.example/Runner", "uno dos" })
	void una_imagen_sin_digest_frena_el_arranque(String image) {
		Map<String, String> values = Configs.valid();
		values.put("profile.java21-junit.image", image.endsWith(":") ? image + "a".repeat(64) : image);

		rejected(values, "profile.java21-junit.image");
	}

	@ParameterizedTest
	@ValueSource(strings = { "http://localhost:8080", "http://127.0.0.1:8080/", "http://[::1]:8080",
			"https://aulaquest.example:8443", "http://localhost:1", "https://aulaquest.example:65535" })
	void https_o_la_propia_maquina(String url) throws Exception {
		Map<String, String> values = Configs.valid();
		values.put("monolith.url", url);

		assertThat(load(values).monolithUrl().getPath()).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { "http://aulaquest.example", "http://localhost.example", "http://127.0.0.1.example",
			"http://usuario@localhost", "ftp://localhost", "localhost:8080", "https://usuario:clave@aulaquest.example",
			"https://aulaquest.example/otra", "https://aulaquest.example?a=1", "https://aulaquest.example#a",
			"http://localhost:0", "http://localhost:65536", "https://aulaquest.example:99999",
			"https://aulaquest.example:99999999999", "https://aulaquest.example:", "http://[::1]:" })
	void cualquier_otra_url_frena_el_arranque_sin_repetirla(String url) {
		Map<String, String> values = Configs.valid();
		values.put("monolith.url", url);

		assertThatThrownBy(() -> load(values)).isInstanceOf(ConfigException.class)
				.hasMessageContaining("monolith.url").hasMessageNotContaining(url);
	}

	@ParameterizedTest
	@CsvSource({ "max-cpus, 0", "max-cpus, 65", "max-cpus, NaN", "max-pids, 0", "max-pids, 4097", "max-pids, -1",
			"max-memory-mb, 0", "max-memory-mb, 65537", "max-memory-mb, 1g", "max-timeout-seconds, 0",
			"max-timeout-seconds, 601" })
	void un_techo_fuera_de_rango_frena_el_arranque(String key, String value) {
		Map<String, String> values = Configs.valid();
		values.put("profile.java21-junit." + key, value);

		rejected(values, key);
	}

	@Test
	void falta_un_techo_un_perfil_o_sobra_una_clave() {
		Map<String, String> withoutCeiling = Configs.valid();
		withoutCeiling.remove("profile.java21-junit.max-memory-mb");
		rejected(withoutCeiling, "Falta profile.java21-junit.max-memory-mb");

		Map<String, String> withoutProfiles = Configs.valid();
		withoutProfiles.keySet().removeIf(key -> key.startsWith("profile."));
		rejected(withoutProfiles, "al menos un perfil");

		Map<String, String> misspelled = Configs.valid();
		misspelled.put("profile.java21-junit.max-memory", "1");
		rejected(misspelled, "profile.java21-junit.max-memory");

		Map<String, String> unknownProfile = Configs.valid();
		unknownProfile.put("profile.python.image", Configs.IMAGE);
		rejected(unknownProfile, "profile.python.image");
	}

	@Test
	void una_clave_repetida_frena_el_arranque() throws Exception {
		Path file = Configs.write(dir, Configs.valid());
		Files.writeString(file, Files.readString(file) + "\nprofile.java21-junit.max-memory-mb=60000");

		assertThatThrownBy(() -> GraderConfig.load(file, name -> Configs.TOKEN)).hasMessageContaining("repetida");
	}

	@Test
	void la_credencial_sale_de_un_archivo_sin_el_salto_de_linea() throws Exception {
		Path secret = Files.writeString(dir.resolve("token"), Configs.TOKEN + "\r\n");
		Map<String, String> values = Configs.valid();
		values.put("worker.token-file", secret.toString().replace('\\', '/'));

		GraderConfig config = GraderConfig.load(Configs.write(dir, values), name -> null);

		assertThat(config.token().authorization()).isEqualTo("Bearer " + Configs.TOKEN);
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "con espacio", "ñandú", "a/b" })
	void un_worker_id_que_el_monolito_no_acepta_frena_el_arranque(String id) {
		Map<String, String> values = Configs.valid();
		values.put("worker.id", id);

		rejected(values, "worker.id");
		values.put("worker.id", "g".repeat(101));
		rejected(values, "worker.id");
	}

	@Test
	void un_archivo_de_mas_de_su_tope_no_se_lee() throws Exception {
		Path file = Configs.write(dir, Configs.valid());
		Files.writeString(file, Files.readString(file) + "\n#" + "x".repeat(64 * 1024));
		assertThatThrownBy(() -> GraderConfig.load(file, name -> Configs.TOKEN)).hasMessageContaining("pasa de");

		// Sin tope valdría: lo que sobra son saltos de línea, que se sacan.
		Path secret = Files.writeString(dir.resolve("token"), Configs.TOKEN + "\n".repeat(600));
		Map<String, String> values = Configs.valid();
		values.put("worker.token-file", secret.toString().replace('\\', '/'));
		assertThatThrownBy(() -> GraderConfig.load(Configs.write(dir, values), name -> null))
				.hasMessageContaining("worker.token-file").hasMessageContaining("pasa de");
	}

	@Test
	void la_credencial_va_en_un_solo_lugar() throws Exception {
		Path file = Configs.write(dir, Configs.valid());
		assertThatThrownBy(() -> GraderConfig.load(file, name -> null)).hasMessageContaining("solo una");

		Map<String, String> both = Configs.valid();
		both.put("worker.token-file", "no-importa");
		rejected(both, "solo una");
	}

	@Test
	void la_credencial_no_sale_en_toString_ni_en_un_error() throws Exception {
		assertThat(load(Configs.valid()).toString()).contains("oculta").doesNotContain(Configs.TOKEN);

		for (String bad : new String[] { "corta", Configs.TOKEN + " con espacio", "x".repeat(513) }) {
			assertThatThrownBy(() -> GraderConfig.load(Configs.write(dir, Configs.valid()), name -> bad))
					.isInstanceOf(ConfigException.class).hasMessageNotContaining(bad);
		}
		// Pegada en una línea suelta del archivo es una "clave desconocida": tampoco se repite.
		Map<String, String> pasted = Configs.valid();
		pasted.put(Configs.TOKEN, "");
		assertThatThrownBy(() -> load(pasted)).hasMessageContaining("no se conocen")
				.hasMessageNotContaining(Configs.TOKEN);
	}
}
