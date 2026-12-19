package com.aulaquest.platform.spi.page;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PagesTest {

	@Test
	void acepta_hasta_el_tamano_maximo() {
		assertThat(Pages.request(0, PageResponse.MAX_SIZE, Sort.by("id")).getPageSize()).isEqualTo(PageResponse.MAX_SIZE);
	}

	@ParameterizedTest
	@CsvSource({"-1, 20", "0, 0", "0, 101"})
	void fuera_de_los_limites_es_un_error_del_pedido(int page, int size) {
		assertThatThrownBy(() -> Pages.request(page, size, Sort.by("id"))).isInstanceOf(ProblemException.class);
	}
}
