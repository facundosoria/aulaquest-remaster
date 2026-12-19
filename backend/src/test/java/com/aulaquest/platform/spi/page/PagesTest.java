package com.aulaquest.platform.spi.page;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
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

	/** La última fila tiene que caber en un int: 2147483647 es la más alta. */
	@ParameterizedTest
	@CsvSource({"21474835, 100", "2147483646, 1", "1073741822, 2"})
	void acepta_paginas_altas_mientras_la_ultima_fila_quepa(int page, int size) {
		assertThat(Pages.request(page, size, Sort.by("id")).getOffset()).isEqualTo((long) page * size);
	}

	/** Lo que encontró la revisión: el historial respondía 500 con {@code page=21474837&size=100}. */
	@ParameterizedTest
	@CsvSource({"21474837, 100", "21474836, 100", "2147483647, 1", "1073741823, 2", "2147483647, 100"})
	void una_pagina_mas_alla_de_lo_que_cabe_es_un_error_del_pedido(int page, int size) {
		assertThatThrownBy(() -> Pages.request(page, size, Sort.by("id")))
				.isInstanceOfSatisfying(ProblemException.class,
						problem -> assertThat(problem.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
	}
}
