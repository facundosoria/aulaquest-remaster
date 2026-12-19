package com.aulaquest.theoretical.domain.grading;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import com.aulaquest.theoretical.domain.rules.Json;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Lo obtenido por pregunta y la nota (criterios 16 y 17). */
class GradeTest {

	/** Criterio 16, pregunta por pregunta: 20 − 20 + 20 + 20 + 5 + 0 = 45. */
	@Test
	void las_seis_del_criterio_16_dan_45() {
		List<BigDecimal> obtenido = new ArrayList<>();
		List<BigDecimal> posible = new ArrayList<>();
		pregunta(obtenido, posible, QuestionType.MULTIPLE_CHOICE, "20", "{\"mode\":\"SINGLE\",\"correct\":\"b\"}",
				"{\"selected\":[\"b\"]}", "20.00");
		pregunta(obtenido, posible, QuestionType.TRUE_FALSE, "20", "{\"value\":true,\"floor\":-100}", "{\"value\":false}",
				"-20.00");
		pregunta(obtenido, posible, QuestionType.SHORT_ANSWER, "20", "{\"accepted\":[\"zanahoria\"],\"typoTolerance\":false}",
				"{\"text\":\"Zanahória \"}", "20.00");
		pregunta(obtenido, posible, QuestionType.NUMERIC, "20", "{\"value\":3.14,\"tolerance\":0.01}", "{\"value\":3.15}",
				"20.00");
		pregunta(obtenido, posible, QuestionType.MATCHING, "10",
				"{\"pairs\":{\"l1\":\"r1\",\"l2\":\"r2\",\"l3\":\"r3\",\"l4\":\"r4\"}}",
				"{\"pairs\":{\"l1\":\"r1\",\"l2\":\"r2\",\"l3\":\"r4\",\"l4\":\"r3\"}}", "5.00");
		pregunta(obtenido, posible, QuestionType.ORDERING, "10", "{\"order\":[\"a\",\"b\"]}", null, "0.00");

		assertThat(Grade.of(obtenido, posible)).isEqualByComparingTo("45.00");
	}

	/** Criterio 17: todo mal con penalidad no da negativo. */
	@Test
	void todo_mal_con_penalidad_da_0() {
		List<BigDecimal> obtenido = List.of(new BigDecimal("-50.00"), new BigDecimal("-50.00"));
		assertThat(Grade.of(obtenido, List.of(new BigDecimal("50"), new BigDecimal("50")))).isEqualByComparingTo("0.00");
	}

	@Test
	void tres_tercios_todo_bien_dan_100_y_se_redondea_half_up() {
		List<BigDecimal> tercios = List.of(new BigDecimal("33.33"), new BigDecimal("33.33"), new BigDecimal("33.33"));
		assertThat(Grade.of(tercios, tercios)).isEqualByComparingTo("100.00");
		assertThat(Grade.earned(new BigDecimal("33.33"), new BigDecimal("0.3333"))).isEqualByComparingTo("11.11");
		assertThat(Grade.earned(new BigDecimal("10"), new BigDecimal("0.125"))).isEqualByComparingTo("1.25");
		assertThat(Grade.earned(new BigDecimal("0.10"), new BigDecimal("0.25"))).isEqualByComparingTo("0.03");
	}

	@Test
	void hay_un_corrector_por_tipo() {
		for (QuestionType type : QuestionType.values()) {
			assertThat(Correctors.of(type).type()).isEqualTo(type);
		}
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> Correctors.byType(List.of(new TrueFalseCorrector())))
				.isInstanceOf(IllegalStateException.class);
	}

	private static void pregunta(List<BigDecimal> obtenido, List<BigDecimal> posible, QuestionType type, String puntos,
			String clave, String respuesta, String esperado) {
		BigDecimal fraccion = Correctors.of(type).score(Json.parse(clave), respuesta == null ? null : Json.parse(respuesta));
		BigDecimal gano = Grade.earned(new BigDecimal(puntos), fraccion);
		assertThat(gano).as(type.name()).isEqualByComparingTo(esperado);
		obtenido.add(gano);
		posible.add(new BigDecimal(puntos));
	}
}
