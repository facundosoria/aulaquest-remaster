package com.aulaquest.grading.spi;

import java.math.BigDecimal;

/** Los puntos y las pruebas de una suite, como los mandó el worker. Puntos con dos decimales. */
public record SuiteResult(String suiteId, BigDecimal earned, BigDecimal max, int passedTests, int totalTests) {
}
