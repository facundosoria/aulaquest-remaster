package com.aulaquest.platform.infrastructure.json;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.function.ToIntFunction;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.jackson.autoconfigure.JsonFactoryBuilderCustomizer;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonParser;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.core.json.JsonFactoryBuilder;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.ext.javatime.deser.InstantDeserializer;
import tools.jackson.databind.ext.javatime.deser.LocalDateDeserializer;
import tools.jackson.databind.module.SimpleModule;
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
 *
 * <p>Y una fecha tiene que caer entre 1900 y 9999: una como {@code +999999999-12-31} se lee bien en Java y la base
 * no la puede guardar. Es ilegible y responde 400 ({@code PLAN.md} §11 n.º 222).
 *
 * <p>Y ningún texto puede traer U+0000 ni un surrogate suelto ({@link NulRejectingParser}, n.º 221 y 670).
 */
@Configuration
public class JsonConfig {

	/** La de Boot, con sus mismos ajustes, y que además rechaza U+0000. */
	@Bean
	JsonFactory jsonFactory(ObjectProvider<JsonFactoryBuilderCustomizer> customizers) {
		JsonFactoryBuilder builder = JsonFactory.builder();
		customizers.orderedStream().forEach(customizer -> customizer.customize(builder));
		return new NulRejectingJsonFactory(builder);
	}

	@Bean
	JsonMapperBuilderCustomizer enumsByNameOnly() {
		return builder -> builder.enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS);
	}

	static final int MIN_YEAR = 1900;
	static final int MAX_YEAR = 9999;

	@Bean
	JsonMapperBuilderCustomizer datesInRange() {
		return builder -> builder.addModule(new SimpleModule()
				.addDeserializer(LocalDate.class,
						new InRange<>(LocalDate.class, LocalDateDeserializer.INSTANCE, LocalDate::getYear))
				.addDeserializer(Instant.class, new InRange<>(Instant.class, InstantDeserializer.INSTANT,
						instant -> instant.atOffset(ZoneOffset.UTC).getYear())));
	}

	@Bean
	JsonMapperBuilderCustomizer strictIntegers() {
		return builder -> builder.withCoercionConfig(LogicalType.Integer, integers -> integers
				.setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
				.setCoercion(CoercionInputShape.String, CoercionAction.Fail));
	}

	/** La lectura de siempre, y después el año. */
	private static final class InRange<T> extends StdDeserializer<T> {

		private final ValueDeserializer<? extends T> delegate;
		private final ToIntFunction<T> year;

		InRange(Class<T> type, ValueDeserializer<? extends T> delegate, ToIntFunction<T> year) {
			super(type);
			this.delegate = delegate;
			this.year = year;
		}

		@Override
		public T deserialize(JsonParser parser, DeserializationContext context) {
			T value = delegate.deserialize(parser, context);
			if (value != null && (year.applyAsInt(value) < MIN_YEAR || year.applyAsInt(value) > MAX_YEAR)) {
				return context.reportInputMismatch(this, "La fecha tiene que estar entre los años %d y %d", MIN_YEAR,
						MAX_YEAR);
			}
			return value;
		}
	}
}
