package com.aulaquest.community.domain.rules;

import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La parte pura de los criterios 9 y 10: qué deja un voto sobre el que había. */
class VoteRulesTest {

	@ParameterizedTest(name = "había {0}, pide {1}: queda {2}, el puntaje cambia {3}")
	@CsvSource({
			"0, 1, 1, 1",
			"0, -1, -1, -1",
			"1, 1, 0, -1",
			"-1, -1, 0, 1",
			"1, -1, -1, -2",
			"-1, 1, 1, 2",
	})
	void un_voto_suma_retira_o_invierte(int habia, int pide, int queda, int cambia) {
		VoteRules.Transition transicion = VoteRules.apply(habia, pide);

		assertThat(transicion.myVote()).isEqualTo(queda);
		assertThat(transicion.scoreDelta()).isEqualTo(cambia);
		assertThat(transicion.removes()).isEqualTo(queda == 0);
	}

	@Test
	void el_voto_es_1_o_menos_1() {
		assertThat(VoteRules.value(1)).isEqualTo(1);
		assertThat(VoteRules.value(-1)).isEqualTo(-1);
		for (Integer malo : new Integer[] {null, 0, 2, -2, 100}) {
			assertThatThrownBy(() -> VoteRules.value(malo)).isInstanceOfSatisfying(ProblemException.class,
					e -> assertThat(e.type()).isEqualTo(ProblemType.VALIDATION_ERROR));
		}
	}

	@Test
	void no_se_vota_lo_propio() {
		UUID autor = UUID.randomUUID();

		assertThatThrownBy(() -> VoteRules.requireNotOwn(autor, autor)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));
		VoteRules.requireNotOwn(autor, UUID.randomUUID());
	}
}
