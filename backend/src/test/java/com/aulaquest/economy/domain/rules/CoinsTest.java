package com.aulaquest.economy.domain.rules;

import java.math.BigDecimal;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CoinsTest {

	private static final BigDecimal TOPE = new BigDecimal("1000000");

	@Test
	void un_centavo_pasa_y_queda_con_dos_decimales() {
		assertThat(Coins.amount(new BigDecimal("0.01"), TOPE)).isEqualByComparingTo("0.01").hasScaleOf(2);
		assertThat(Coins.amount(new BigDecimal("50"), TOPE)).isEqualTo(new BigDecimal("50.00"));
	}

	@Test
	void el_tope_justo_pasa_y_un_centavo_mas_no() {
		assertThat(Coins.amount(new BigDecimal("1000000"), TOPE)).isEqualByComparingTo("1000000");
		assertThatThrownBy(() -> Coins.amount(new BigDecimal("1000000.01"), TOPE)).isInstanceOf(ProblemException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = {"0", "0.00", "-1", "0.001", "10.005", "1.999"})
	void cero_negativo_o_con_tres_decimales_no_pasa_y_nunca_se_redondea(String monto) {
		assertThatThrownBy(() -> Coins.amount(new BigDecimal(monto), TOPE)).isInstanceOf(ProblemException.class);
	}

	@Test
	void ceros_de_mas_a_la_derecha_no_son_decimales() {
		assertThat(Coins.amount(new BigDecimal("1.500"), TOPE)).isEqualTo(new BigDecimal("1.50"));
	}

	@Test
	void sin_monto_no_pasa() {
		assertThatThrownBy(() -> Coins.amount(null, TOPE)).isInstanceOf(ProblemException.class);
	}

	@Test
	void el_saldo_va_de_cero_al_maximo() {
		assertThat(Coins.isBalance(BigDecimal.ZERO)).isTrue();
		assertThat(Coins.isBalance(new BigDecimal("9999999999.99"))).isTrue();
		assertThat(Coins.isBalance(new BigDecimal("10000000000.00"))).isFalse();
		assertThat(Coins.isBalance(new BigDecimal("-0.01"))).isFalse();
		assertThat(Coins.isBalance(new BigDecimal("1.001"))).isFalse();
	}

	@Test
	void lo_que_entra_hasta_el_maximo() {
		assertThat(Coins.room(new BigDecimal("9999999999.00"))).isEqualTo(new BigDecimal("0.99"));
		assertThat(Coins.room(Coins.MAX_BALANCE)).isEqualByComparingTo("0");
	}
}
