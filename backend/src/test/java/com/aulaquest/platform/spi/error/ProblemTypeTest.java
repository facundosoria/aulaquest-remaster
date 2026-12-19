package com.aulaquest.platform.spi.error;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProblemTypeTest {

	@Test
	void los_codigos_son_unicos_y_en_kebab_case() {
		assertThat(Arrays.stream(ProblemType.values()).map(ProblemType::code))
				.doesNotHaveDuplicates()
				.allMatch(code -> code.matches("[a-z]+(-[a-z]+)*"));
	}

	@Test
	void todo_tipo_es_un_error_de_cliente_o_de_servidor() {
		assertThat(ProblemType.values()).allMatch(type -> type.status() >= 400 && type.status() < 600);
	}
}
