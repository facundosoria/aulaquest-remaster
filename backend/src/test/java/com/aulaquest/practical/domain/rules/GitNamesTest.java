package com.aulaquest.practical.domain.rules;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** La forma de los nombres que terminan en una URL de GitHub: lista de lo permitido. */
class GitNamesTest {

	@Test
	void una_cuenta_tiene_de_1_a_39_letras_digitos_o_guiones() {
		assertThat(GitNames.isAccount("escuela-demo")).isTrue();
		assertThat(GitNames.isAccount("a")).isTrue();
		assertThat(GitNames.isAccount("a".repeat(39))).isTrue();
		assertThat(GitNames.isAccount("a".repeat(40))).isFalse();
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "-a", "a-", "a/b", "a.b", "a_b", "a b", "..", "a%2f", "ñandu", "a\n", "a?x=1", "a#b"})
	void lo_que_no_es_una_cuenta(String login) {
		assertThat(GitNames.isAccount(login)).isFalse();
	}

	@Test
	void un_repositorio_tiene_de_1_a_100_caracteres_de_la_lista() {
		assertThat(GitNames.isRepository("plantilla-tp1_v2.0")).isTrue();
		assertThat(GitNames.isRepository("a".repeat(100))).isTrue();
		assertThat(GitNames.isRepository("a".repeat(101))).isFalse();
		assertThat(GitNames.isRepository("...")).isTrue();
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", ".", "..", "a/b", "a\\b", "a b", "a?b", "a#b", "a%2e", "ñ", "a\u0000", "a\r\nHost: x"})
	void lo_que_no_es_un_repositorio(String nombre) {
		assertThat(GitNames.isRepository(nombre)).isFalse();
	}

	@Test
	void un_commit_son_40_hexadecimales_en_minuscula() {
		assertThat(GitNames.isCommitSha("0123456789abcdef0123456789abcdef01234567")).isTrue();
		assertThat(GitNames.isCommitSha("0123456789ABCDEF0123456789abcdef01234567")).isFalse();
		assertThat(GitNames.isCommitSha("0123456789abcdef0123456789abcdef0123456")).isFalse();
		assertThat(GitNames.isCommitSha("0123456789abcdef0123456789abcdef012345678")).isFalse();
		assertThat(GitNames.isCommitSha("0123456789abcdef0123456789abcdef0123456g")).isFalse();
		assertThat(GitNames.isCommitSha("main")).isFalse();
		assertThat(GitNames.isCommitSha(null)).isFalse();
	}

	@Test
	void el_repositorio_de_un_intento_es_aq_y_su_id_sin_datos_del_alumno() {
		UUID intento = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

		assertThat(RepoName.of(intento)).isEqualTo("aq-0f8fad5b-d9cb-469f-a165-70867728950e").hasSize(39);
		assertThat(GitNames.isRepository(RepoName.of(intento))).isTrue();
	}
}
