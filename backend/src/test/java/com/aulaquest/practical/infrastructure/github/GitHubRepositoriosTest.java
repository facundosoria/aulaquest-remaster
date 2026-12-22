package com.aulaquest.practical.infrastructure.github;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;
import java.util.zip.GZIPInputStream;

import com.aulaquest.practical.domain.port.GitHost;
import com.aulaquest.practical.domain.port.GitHost.Branch;
import com.aulaquest.practical.domain.port.GitHost.FileContent;
import com.aulaquest.practical.domain.port.GitHost.RepositoryInfo;
import com.aulaquest.practical.domain.port.GitHost.TreeFile;
import com.aulaquest.practical.domain.port.GitHostException;
import com.aulaquest.practical.domain.port.GitHostException.Reason;
import com.aulaquest.practical.domain.port.GitRepository;
import com.aulaquest.testsupport.FakeGitHub;
import com.aulaquest.testsupport.FakeGitHub.Commit;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.aulaquest.practical.infrastructure.github.GitHubDePrueba.ALUMNO;
import static com.aulaquest.practical.infrastructure.github.GitHubDePrueba.INSTALACION;
import static com.aulaquest.practical.infrastructure.github.GitHubDePrueba.PLANTILLA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/** Qué lee y qué escribe el adaptador: el canje, los repositorios y los commits. */
@Timeout(60)
class GitHubRepositoriosTest {

	private static final String ALUMNO_EN_GITHUB = "escuela/aq-1";

	private final GitHubDePrueba prueba = new GitHubDePrueba().conPlantilla();
	private final FakeGitHub gitHub = prueba.gitHub;
	private final GitHost host = prueba.host;

	@AfterEach
	void cerrar() {
		prueba.close();
	}

	private static FileContent archivo(String ruta, String contenido) {
		return new FileContent(ruta, contenido.getBytes(StandardCharsets.UTF_8), false);
	}

	private static void falla(Reason motivo, ThrowingCallable operacion) {
		assertThatThrownBy(operacion).isInstanceOfSatisfying(GitHostException.class,
				e -> assertThat(e.reason()).isEqualTo(motivo));
	}

	private String repositorioDeAlumno() {
		host.createPrivateRepository(ALUMNO);
		return host.initialCommit(ALUMNO, List.of(archivo("a.txt", "a"), archivo("b.txt", "b")));
	}

	// --- Lo que no se escribe ---

	/** Uno que se creó sin ser privado y falló, o que alguien hizo público: el reintento no lo da por bueno. */
	@ParameterizedTest
	@ValueSource(strings = {"public", "internal"})
	void un_repositorio_que_ya_existe_y_no_es_privado_es_una_falla_y_no_se_escribe(String visibilidad) {
		gitHub.repository(ALUMNO_EN_GITHUB, visibilidad, false);

		falla(Reason.UNAVAILABLE, () -> host.createPrivateRepository(ALUMNO));

		assertThat(gitHub.requestsTo("/git/")).isEmpty();
	}

	@Test
	void un_arbol_con_una_ruta_que_es_carpeta_de_otra_no_se_guarda() {
		String base = repositorioDeAlumno();

		falla(Reason.UNAVAILABLE,
				() -> host.commit(ALUMNO, base, List.of(archivo("c", "1"), archivo("c/d", "2")), List.of()));

		assertThat(gitHub.head(ALUMNO_EN_GITHUB, "main").sha()).isEqualTo(base);
	}

	/** Con la lista incompleta no se sabe qué hay: borrar a ciegas dejaría el archivo sin avisar. */
	@Test
	void borrar_con_el_arbol_incompleto_falla_y_no_mueve_main() {
		String base = repositorioDeAlumno();
		gitHub.truncatingTrees();

		falla(Reason.UNAVAILABLE, () -> host.commit(ALUMNO, base, List.of(), List.of("a.txt")));

		assertThat(gitHub.head(ALUMNO_EN_GITHUB, "main").sha()).isEqualTo(base);
	}

	// --- La conexión ---

	@Test
	void la_direccion_de_instalacion_lleva_el_state_codificado() {
		assertThat(host.installationUrl("a&b=c")).hasToString(
				gitHub.url() + "/apps/" + FakeGitHub.APP_SLUG + "/installations/new?state=a%26b%3Dc");
	}

	@Test
	void el_code_dice_si_esa_persona_ve_la_instalacion_y_sirve_una_vez() {
		String code = gitHub.code(5L, INSTALACION);

		assertThat(host.userCanSeeInstallation(code, INSTALACION)).isTrue();
		assertThat(host.userCanSeeInstallation(code, INSTALACION)).isFalse();
		assertThat(host.userCanSeeInstallation(gitHub.code(5L), INSTALACION)).isFalse();
		assertThat(host.userCanSeeInstallation("a&client_id=otro", INSTALACION)).isFalse();
		assertThat(host.userCanSeeInstallation("a".repeat(513), INSTALACION)).isFalse();
		assertThat(host.userCanSeeInstallation(null, INSTALACION)).isFalse();
	}

	@Test
	void la_instalacion_se_busca_en_todas_las_paginas() {
		Long[] muchas = LongStream.rangeClosed(1000, 1100).boxed().toArray(Long[]::new);

		assertThat(host.userCanSeeInstallation(gitHub.code(muchas), 1100)).isTrue();
		assertThat(host.userCanSeeInstallation(gitHub.code(muchas), 1101)).isFalse();
	}

	/** El client secret mal puesto no es culpa de quien vuelve de GitHub: no se confunde con un code rechazado. */
	@Test
	void si_github_rechaza_a_la_app_es_un_error_y_no_un_code_malo() {
		try (GitHubDePrueba malConfigurado = new GitHubDePrueba(Map.of("client-secret", "otro"))) {
			falla(Reason.UNAVAILABLE, () -> malConfigurado.host.userCanSeeInstallation("x", INSTALACION));
		}
	}

	@Test
	void la_instalacion_dice_si_es_de_una_organizacion() {
		gitHub.installation(9, "persona_empresa", "User");

		assertThat(host.installation(9)).contains(new GitHost.Installation("persona_empresa", false));
		assertThat(host.installation(404)).isEmpty();
		assertThat(host.installation(-1)).isEmpty();
	}

	// --- Leer ---

	@ParameterizedTest
	@CsvSource({"private, true", "public, false", "internal, false"})
	void solo_private_es_privado(String visibilidad, boolean privado) {
		gitHub.repository("escuela/otro", visibilidad, false);

		assertThat(host.repository(new GitRepository(INSTALACION, "escuela", "otro")))
				.contains(new RepositoryInfo(privado, false));
	}

	@Test
	void lo_que_no_esta_es_vacio_o_no_encontrado() {
		GitRepository noEsta = new GitRepository(INSTALACION, "escuela", "no-esta");
		gitHub.repository("escuela/vacio", "private", true);

		assertThat(host.repository(PLANTILLA)).contains(new RepositoryInfo(true, true));
		assertThat(host.repository(noEsta)).isEmpty();
		assertThat(host.branchHead(PLANTILLA, Branch.TESTS)).contains(prueba.punta("tests"));
		assertThat(host.branchHead(new GitRepository(INSTALACION, "escuela", "vacio"), Branch.MAIN)).isEmpty();
		falla(Reason.NOT_FOUND, () -> host.branchHead(noEsta, Branch.MAIN));
		falla(Reason.NOT_FOUND, () -> host.tree(PLANTILLA, "a".repeat(40)));
		falla(Reason.NOT_FOUND, () -> host.tarball(PLANTILLA, "a".repeat(40)));
	}

	/** Que la instalación ya no esté no es que falte un repositorio: no se contesta "vacío". */
	@Test
	void sin_la_instalacion_no_se_dice_que_el_repositorio_no_esta() {
		falla(Reason.UNAVAILABLE, () -> host.repository(new GitRepository(404, "escuela", "plantilla")));
	}

	@Test
	void el_arbol_trae_solo_los_archivos_regulares_con_su_tamanio() {
		String commit = gitHub.commit("escuela/plantilla", "main",
				Map.of("src/ñandú.txt", "ñ", "mvnw", "#!", "enlace", "mvnw", "modulo", "x"),
				Map.of("src/ñandú.txt", "100644", "mvnw", "100755", "enlace", "120000", "modulo", "160000"));

		GitHost.Tree tree = host.tree(PLANTILLA, commit);

		assertThat(tree.truncated()).isFalse();
		assertThat(tree.files()).extracting(TreeFile::path, TreeFile::size, TreeFile::executable).containsExactlyInAnyOrder(
				tuple("src/ñandú.txt", 2L, false),
				tuple("mvnw", 2L, true));
		String blob = tree.files().stream().filter(file -> file.path().endsWith("txt")).findFirst().orElseThrow().blobSha();
		assertThat(host.blob(PLANTILLA, blob)).isEqualTo("ñ".getBytes(StandardCharsets.UTF_8));
	}

	@Test
	void la_descarga_es_un_tar_comprimido_con_una_carpeta_raiz() throws IOException {
		try (GZIPInputStream tar = new GZIPInputStream(host.tarball(PLANTILLA, prueba.punta("tests")))) {
			assertThat(new String(tar.readNBytes(100), StandardCharsets.UTF_8)).contains("/MainTest.java");
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"main", "../../x", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa/", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"})
	void lo_que_no_es_un_id_de_git_no_llega_a_una_direccion(String sha) {
		assertThatThrownBy(() -> host.tree(PLANTILLA, sha)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> host.blob(PLANTILLA, sha)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> host.tarball(PLANTILLA, sha)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> host.commit(PLANTILLA, sha, List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
		assertThat(gitHub.requestsTo("/git/")).isEmpty();
	}

	// --- Escribir ---

	@Test
	void crea_el_repositorio_privado_y_si_ya_esta_no_lo_toca() {
		assertThat(host.createPrivateRepository(ALUMNO)).isTrue();
		assertThat(host.repository(ALUMNO)).contains(new RepositoryInfo(true, false));
		Commit antes = gitHub.head(ALUMNO_EN_GITHUB, "main");

		assertThat(host.createPrivateRepository(ALUMNO)).isFalse();

		assertThat(gitHub.head(ALUMNO_EN_GITHUB, "main").sha()).isEqualTo(antes.sha());
	}

	@Test
	void si_no_se_puede_crear_por_otra_cosa_no_se_dice_que_ya_estaba() {
		gitHub.failing("/orgs/", 422);
		falla(Reason.UNAVAILABLE, () -> host.createPrivateRepository(ALUMNO));

		gitHub.answering("/orgs/", 201, "{\"private\": false}".getBytes(StandardCharsets.UTF_8));
		falla(Reason.UNAVAILABLE, () -> host.createPrivateRepository(ALUMNO));
	}

	@Test
	void el_commit_inicial_es_uno_solo_con_esos_archivos_y_la_identidad_neutra() {
		host.createPrivateRepository(ALUMNO);
		byte[] binario = {0, (byte) 0xff, (byte) 0xfe, 10};
		List<FileContent> archivos = List.of(archivo("src/Main.java", "clase ñ\r\n"),
				new FileContent("mvnw", binario, true));

		host.initialCommit(ALUMNO, archivos);
		String sha = host.initialCommit(ALUMNO, archivos);

		Commit commit = gitHub.head(ALUMNO_EN_GITHUB, "main");
		assertThat(commit.sha()).isEqualTo(sha);
		assertThat(commit.parents()).isEmpty();
		assertThat(commit.files()).containsOnlyKeys("src/Main.java", "mvnw").containsEntry("mvnw", binario)
				.containsEntry("src/Main.java", "clase ñ\r\n".getBytes(StandardCharsets.UTF_8));
		assertThat(gitHub.mode(ALUMNO_EN_GITHUB, "main", "mvnw")).isEqualTo("100755");
		assertThat(List.of(commit.authorName(), commit.authorEmail(), commit.committerName(), commit.committerEmail()))
				.containsExactly("AulaQuest", "commits@aulaquest.invalid", "AulaQuest", "commits@aulaquest.invalid");
	}

	/** Una cuenta puede llamar de otra forma a la rama con la que nace un repositorio. */
	@Test
	void el_commit_inicial_crea_main_si_el_repositorio_nacio_con_otra_rama() {
		gitHub.repository(ALUMNO_EN_GITHUB, "private", false);
		gitHub.commit(ALUMNO_EN_GITHUB, "master", Map.of("README.md", "x"));

		String sha = host.initialCommit(ALUMNO, List.of(archivo("a.txt", "a")));

		assertThat(gitHub.head(ALUMNO_EN_GITHUB, "main").sha()).isEqualTo(sha);
	}

	@Test
	void guardar_escribe_borra_y_deja_el_resto_sobre_el_commit_anterior() {
		String base = repositorioDeAlumno();

		String sha = host.commit(ALUMNO, base, List.of(archivo("c/d.txt", "d")), List.of("a.txt", "no-esta.txt", "c"));

		Commit commit = gitHub.head(ALUMNO_EN_GITHUB, "main");
		assertThat(commit.sha()).isEqualTo(sha);
		assertThat(commit.parents()).containsExactly(base);
		assertThat(commit.files()).containsOnlyKeys("b.txt", "c/d.txt");
		assertThat(commit.authorEmail()).isEqualTo("commits@aulaquest.invalid");
	}

	@Test
	void borrar_solo_lo_que_no_esta_deja_los_mismos_archivos() {
		String base = repositorioDeAlumno();

		host.commit(ALUMNO, base, List.of(), List.of("no-esta.txt"));

		assertThat(gitHub.head(ALUMNO_EN_GITHUB, "main").files()).containsOnlyKeys("a.txt", "b.txt");
	}

	@Test
	void sobre_un_commit_anterior_es_conflicto_y_main_no_cambia() {
		String base = repositorioDeAlumno();
		String ultimo = host.commit(ALUMNO, base, List.of(archivo("a.txt", "2")), List.of());

		falla(Reason.CONFLICT, () -> host.commit(ALUMNO, base, List.of(archivo("a.txt", "3")), List.of()));

		assertThat(gitHub.head(ALUMNO_EN_GITHUB, "main").sha()).isEqualTo(ultimo);
	}

	@Test
	void si_otro_escribe_justo_antes_de_mover_main_es_conflicto_y_queda_lo_del_otro() {
		String base = repositorioDeAlumno();
		gitHub.before("/git/refs/heads/main", () -> gitHub.commit(ALUMNO_EN_GITHUB, "main", Map.of("otro.txt", "x")));

		falla(Reason.CONFLICT, () -> host.commit(ALUMNO, base, List.of(archivo("a.txt", "3")), List.of()));

		assertThat(gitHub.head(ALUMNO_EN_GITHUB, "main").files()).containsOnlyKeys("otro.txt");
	}

	@Test
	void un_rechazo_con_main_en_su_lugar_no_es_un_conflicto() {
		String base = repositorioDeAlumno();
		gitHub.failing("/git/refs/heads/main", 422);

		falla(Reason.UNAVAILABLE, () -> host.commit(ALUMNO, base, List.of(archivo("a.txt", "3")), List.of()));
	}
}
