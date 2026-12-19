package com.aulaquest.economy.domain.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GrantLimitsTest {

	@Test
	void el_monto_va_de_un_centavo_a_un_millon() {
		assertThat(GrantLimits.amount(new BigDecimal("0.01"))).isEqualByComparingTo("0.01");
		assertThat(GrantLimits.amount(new BigDecimal("1000000"))).isEqualByComparingTo("1000000");
		assertThatThrownBy(() -> GrantLimits.amount(new BigDecimal("1000000.01"))).isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> GrantLimits.amount(BigDecimal.ZERO)).isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> GrantLimits.amount(new BigDecimal("1.001"))).isInstanceOf(ProblemException.class);
	}

	@Test
	void doscientos_alumnos_pasan_y_doscientos_uno_no() {
		assertThat(GrantLimits.students(alumnos(200))).hasSize(200);
		assertThatThrownBy(() -> GrantLimits.students(alumnos(201))).isInstanceOf(ProblemException.class);
	}

	@Test
	void una_lista_vacia_o_sin_lista_no_pasa() {
		assertThatThrownBy(() -> GrantLimits.students(List.of())).isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> GrantLimits.students(null)).isInstanceOf(ProblemException.class);
	}

	@Test
	void un_alumno_repetido_o_vacio_no_pasa() {
		UUID uno = UUID.randomUUID();
		assertThatThrownBy(() -> GrantLimits.students(List.of(uno, UUID.randomUUID(), uno)))
				.isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> GrantLimits.students(Arrays.asList(uno, null))).isInstanceOf(ProblemException.class);
	}

	@Test
	void conserva_el_orden_del_pedido() {
		List<UUID> pedido = alumnos(3);
		assertThat(GrantLimits.students(pedido)).containsExactlyElementsOf(pedido);
	}

	private static List<UUID> alumnos(int cuantos) {
		return new ArrayList<>(Stream.generate(UUID::randomUUID).limit(cuantos).toList());
	}
}
