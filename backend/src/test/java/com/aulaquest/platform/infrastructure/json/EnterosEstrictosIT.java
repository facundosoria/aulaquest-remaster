package com.aulaquest.platform.infrastructure.json;

import java.math.BigDecimal;

import com.aulaquest.testsupport.IntegrationTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Un campo entero solo acepta un entero ({@code valor-cambiado-sin-avisar}, segunda vez: {@code reporting/T2} y
 * {@code market/T3}). Con la configuración de fábrica, Jackson trunca {@code 349.99} a 349 y lee {@code "350"} como
 * 350, y el endpoint responde 2xx con otro valor. El viejo lo rechazaba
 * ({@code services/market/.../dtos/manage/StrictCoinPriceDeserializer.java:33-44}). Se prueba con el
 * {@link JsonMapper} de la aplicación, el mismo que lee los cuerpos de todos los endpoints; un cuerpo que no se
 * puede leer sale como 400 {@code validation-error} ({@code GlobalExceptionHandlerTest}).
 */
@IntegrationTest
class EnterosEstrictosIT {

	private final JsonMapper json;

	@Autowired
	EnterosEstrictosIT(JsonMapper json) {
		this.json = json;
	}

	/** Cada caso cambia un solo campo de un cuerpo que sin ese cambio se lee bien. */
	@ParameterizedTest
	@ValueSource(strings = { "\"objeto\":349.99", "\"objeto\":350.0", "\"objeto\":1e2", "\"objeto\":\"350\"",
			"\"primitivo\":349.99", "\"primitivo\":\"350\"", "\"largo\":349.99", "\"largo\":\"350\"" })
	void un_campo_entero_rechaza_decimales_y_texto(String campo) {
		String cuerpo = "{\"objeto\":1,\"primitivo\":1,\"largo\":1,\"decimal\":1," + campo + "}";

		assertThatThrownBy(() -> json.readValue(cuerpo, Prueba.class)).isInstanceOf(MismatchedInputException.class);
	}

	/**
	 * El control de que la regla no se pasa de largo. No puede fallar sin la regla (la regla solo saca entradas); falla
	 * si se aplica a más tipos que los enteros, por ejemplo a todos o a los decimales: un entero en un campo decimal
	 * (como manda un cliente un monto de {@code economy}) dejaría de leerse.
	 */
	@Test
	void un_entero_se_lee_igual_y_un_campo_decimal_sigue_aceptando_decimales_y_enteros() {
		Prueba leida = json.readValue("{\"objeto\":350,\"primitivo\":-2,\"largo\":9007199254740993,\"decimal\":349.99}",
				Prueba.class);
		Prueba conEntero = json.readValue("{\"objeto\":1,\"primitivo\":1,\"largo\":1,\"decimal\":10}", Prueba.class);

		assertThat(leida).isEqualTo(new Prueba(350, -2, 9007199254740993L, new BigDecimal("349.99")));
		assertThat(conEntero.decimal()).isEqualByComparingTo("10");
	}

	/**
	 * Un enum solo se lee por su nombre (hallazgo B1 de la revisión de {@code community}, {@code regla-con-huecos}): de
	 * fábrica, Jackson lee un número, o un número entre comillas, como la posición del valor, y {@code "operation": 0}
	 * era un crédito y {@code "action": 0} ocultaba. Por nombre se sigue leyendo; el número no.
	 */
	@ParameterizedTest
	@ValueSource(strings = { "0", "1", "\"0\"", "\"1\"" })
	void un_enum_se_lee_por_su_nombre_y_no_por_su_numero(String valor) {
		assertThat(json.readValue("{\"opcion\":\"SEGUNDA\"}", ConEnum.class)).isEqualTo(new ConEnum(Opcion.SEGUNDA));

		assertThatThrownBy(() -> json.readValue("{\"opcion\":" + valor + "}", ConEnum.class))
				.isInstanceOf(MismatchedInputException.class);
	}

	record Prueba(Integer objeto, int primitivo, Long largo, BigDecimal decimal) {
	}

	enum Opcion { PRIMERA, SEGUNDA }

	record ConEnum(Opcion opcion) {
	}
}
