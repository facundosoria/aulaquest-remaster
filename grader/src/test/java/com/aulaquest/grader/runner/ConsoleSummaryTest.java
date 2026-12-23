package com.aulaquest.grader.runner;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class ConsoleSummaryTest {

	/** El final de la salida de la consola 1.14.4 en una corrida sana. */
	private static final String GOOD = """
			Test run finished after 119 ms
			[         4 containers found      ]
			[         0 containers skipped    ]
			[         4 containers started    ]
			[         0 containers aborted    ]
			[         4 containers successful ]
			[         0 containers failed     ]
			[         9 tests found           ]
			[         1 tests skipped         ]
			[         8 tests started         ]
			[         1 tests aborted         ]
			[         6 tests successful      ]
			[         1 tests failed          ]
			""";

	@Test
	void una_tabla_con_todos_los_contenedores_terminados() {
		assertThat(ConsoleSummary.whole(GOOD)).isTrue();
		assertThat(ConsoleSummary.whole("algo que imprimió una prueba\r\n" + GOOD.replace("\n", "\r\n")
				+ "un aviso al apagar\n")).isTrue();
	}

	@Test
	void un_contenedor_salteado_abortado_o_fallido_no() {
		for (String row : List.of("containers skipped", "containers aborted", "containers failed")) {
			assertThat(ConsoleSummary.whole(GOOD.replace("0 " + row, "1 " + row))).as(row).isFalse();
			assertThat(ConsoleSummary.whole(GOOD.replace("0 " + row, "10 " + row))).as(row).isFalse();
		}
	}

	@Test
	void sin_la_tabla_entera_o_con_dos_no_consta() {
		assertThat(ConsoleSummary.whole("")).isFalse();
		assertThat(ConsoleSummary.whole(GOOD.substring(0, GOOD.indexOf("[         9 tests")))).isFalse();
		assertThat(ConsoleSummary.whole(GOOD.replace("[         0 containers failed     ]\n", ""))).isFalse();
		assertThat(ConsoleSummary.whole(GOOD.replace("0 containers failed", "0 containers broken"))).isFalse();
		assertThat(ConsoleSummary.whole(GOOD.replace("0 containers aborted", "algo"))).isFalse();
		// Una falsa del alumno junto a la verdadera, antes o después.
		assertThat(ConsoleSummary.whole(GOOD + GOOD)).isFalse();
		assertThat(ConsoleSummary.whole(GOOD.replace("0 containers aborted", "1 containers aborted") + GOOD)).isFalse();
	}
}
