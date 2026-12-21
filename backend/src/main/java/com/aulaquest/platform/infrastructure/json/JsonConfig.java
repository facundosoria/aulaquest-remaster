package com.aulaquest.platform.infrastructure.json;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.type.LogicalType;

/**
 * Un campo entero de un cuerpo JSON solo acepta un entero, en toda la app. De fábrica, Jackson trunca
 * {@code 349.99} a 349 y lee {@code "350"} como 350, y el endpoint responde 2xx con un valor que nadie pidió
 * ({@code valor-cambiado-sin-avisar}, {@code docs/fallos.md}: {@code reporting/T2} y {@code market/T3}). Como el
 * viejo ({@code services/market/.../dtos/manage/StrictCoinPriceDeserializer.java:33-44}), un decimal o un texto
 * donde va un entero no se lee: el cuerpo es ilegible y {@code GlobalExceptionHandler} responde 400
 * {@code validation-error}. Vale para {@code int}, {@code Integer}, {@code long}, {@code Long} y los demás
 * enteros; los campos {@code BigDecimal} y {@code double} no cambian.
 *
 * <p>Lo mismo con un enum: solo se lee por su nombre. De fábrica, Jackson lee {@code 0} o {@code "0"} como la
 * posición del valor, y {@code "operation": 0} era un crédito en {@code economy} y {@code "action": 0} ocultaba en
 * {@code community} (hallazgo B1 de la revisión de {@code community}, {@code regla-con-huecos}). Con
 * {@link EnumFeature#FAIL_ON_NUMBERS_FOR_ENUMS} el número, con o sin comillas, es ilegible y responde 400.
 */
@Configuration
public class JsonConfig {

	@Bean
	JsonMapperBuilderCustomizer enumsByNameOnly() {
		return builder -> builder.enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS);
	}

	@Bean
	JsonMapperBuilderCustomizer strictIntegers() {
		return builder -> builder.withCoercionConfig(LogicalType.Integer, integers -> integers
				.setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
				.setCoercion(CoercionInputShape.String, CoercionAction.Fail));
	}
}
