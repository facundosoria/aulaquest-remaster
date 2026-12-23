package com.aulaquest.grading.spi;

import java.math.BigDecimal;

/**
 * Los puntos y las pruebas de una suite, como los mandó el worker. Puntos con dos decimales.
 *
 * @param reason por qué la suite no se contó, si el worker lo dijo: un código ({@code NOT_WHOLE})
 */
public record SuiteResult(String suiteId, BigDecimal earned, BigDecimal max, int passedTests, int totalTests,
		String reason) {

	public SuiteResult(String suiteId, BigDecimal earned, BigDecimal max, int passedTests, int totalTests) {
		this(suiteId, earned, max, passedTests, totalTests, null);
	}
}
