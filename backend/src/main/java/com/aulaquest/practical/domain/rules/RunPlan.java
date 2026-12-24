package com.aulaquest.practical.domain.rules;

import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.ObjectReadContext;
import tools.jackson.core.ObjectWriteContext;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;

/**
 * El plan de corrida que {@code practical} le pasa a {@code grading} al encolar ({@code plan.md}, "Entre módulos") y
 * la lista de suites como se guarda en el contenido. Es JSON sin espacios, con las claves siempre en el mismo orden:
 * el mismo plan da siempre los mismos bytes, que es lo que {@code grading} compara para reconocer un pedido repetido.
 *
 * <pre>{@code
 * {"schema":1,"stripComponents":1,
 *  "suites":[{"id":"basicos","selectors":["CalculadoraTest"],"timeoutSeconds":30,"points":30}]}
 * }</pre>
 *
 * {@code stripComponents} es 1 porque el {@code tarball} de GitHub trae una carpeta raíz. El formato lo lee el worker
 * de {@code grading} (su T7), que todavía no existe: se fija con esa tarea ({@code plan.md}, huecos n.º 2).
 */
public final class RunPlan {

	public static final int SCHEMA = 1;
	public static final int REFERENCE_SCHEMA = 2;
	public static final int STRIP_COMPONENTS = 1;

	private static final JsonFactory JSON = JsonFactory.builder()
			.enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
			.build();

	private RunPlan() {
	}

	/** El plan de corrida completo. */
	public static String json(List<PlanSuite> suites) {
		return "{\"schema\":" + SCHEMA + ",\"stripComponents\":" + STRIP_COMPONENTS + ",\"suites\":" + suitesJson(suites)
				+ "}";
	}

	/**
	 * El plan de la prueba de la solución ({@code grading-confianza/plan.md}, "Plan de corrida"): {@code schema} 2 le
	 * dice al worker que ponga {@code tests/reference/} encima de {@code main}. El de las entregas no cambia.
	 */
	public static String referenceJson(List<PlanSuite> suites) {
		return "{\"schema\":" + REFERENCE_SCHEMA + ",\"stripComponents\":" + STRIP_COMPONENTS
				+ ",\"solution\":\"REFERENCE\",\"suites\":" + suitesJson(suites) + "}";
	}

	/** Los bytes del plan de corrida en UTF-8: lo que mide el tope de {@link ContentRules#MAX_SUITES_BYTES}. */
	public static long bytes(List<PlanSuite> suites) {
		return Texts.utf8Bytes(json(suites), Long.MAX_VALUE);
	}

	/**
	 * Los bytes de la lista de suites como la mide la base: PostgreSQL guarda {@code jsonb} y al pasarlo a texto
	 * ({@code suites::text}, lo que mide el {@code CHECK} de {@code practical_content}) pone un espacio después de cada
	 * {@code :} y de cada {@code ,} de la estructura. Los textos quedan igual: {@link ContentRules} no deja entrar
	 * caracteres que haya que escapar de otra forma.
	 */
	public static long storedBytes(List<PlanSuite> suites) {
		long spaces = Math.max(0, suites.size() - 1);
		for (PlanSuite suite : suites) {
			// Cuatro claves: cuatro ':' y tres ','; y una ',' entre cada par de selectores.
			spaces += 4 + 3 + Math.max(0, suite.selectors().size() - 1);
		}
		return Texts.utf8Bytes(suitesJson(suites), Long.MAX_VALUE) + spaces;
	}

	/** La lista de suites sola, como se le pasa a la columna del contenido. */
	public static String suitesJson(List<PlanSuite> suites) {
		StringWriter out = new StringWriter();
		try (JsonGenerator json = JSON.createGenerator(ObjectWriteContext.empty(), out)) {
			json.writeStartArray();
			for (PlanSuite suite : suites) {
				json.writeStartObject();
				json.writeStringProperty("id", suite.id());
				json.writeArrayPropertyStart("selectors");
				for (String selector : suite.selectors()) {
					json.writeString(selector);
				}
				json.writeEndArray();
				json.writeNumberProperty("timeoutSeconds", suite.timeoutSeconds());
				json.writeNumberProperty("points", suite.points());
				json.writeEndObject();
			}
			json.writeEndArray();
		}
		return out.toString();
	}

	/**
	 * Lee lo que escribió {@link #suitesJson}. No revisa los topes (ya se revisaron al guardar): solo la forma.
	 *
	 * @throws IllegalStateException si no tiene esa forma: lo guardado está roto
	 */
	public static List<PlanSuite> readSuites(String json) {
		try (JsonParser parser = JSON.createParser(ObjectReadContext.empty(), json)) {
			expect(parser.nextToken() == JsonToken.START_ARRAY);
			List<PlanSuite> suites = new ArrayList<>();
			while (parser.nextToken() != JsonToken.END_ARRAY) {
				expect(parser.currentToken() == JsonToken.START_OBJECT);
				suites.add(readSuite(parser));
			}
			expect(parser.nextToken() == null);
			return List.copyOf(suites);
		} catch (JacksonException e) {
			throw new IllegalStateException("Las suites guardadas no son JSON válido.", e);
		}
	}

	private static PlanSuite readSuite(JsonParser parser) {
		String id = null;
		List<String> selectors = null;
		Integer timeoutSeconds = null;
		Integer points = null;
		while (parser.nextToken() != JsonToken.END_OBJECT) {
			String name = parser.currentName();
			JsonToken value = parser.nextToken();
			switch (name) {
				case "id" -> {
					expect(value == JsonToken.VALUE_STRING);
					id = parser.getString();
				}
				case "selectors" -> {
					expect(value == JsonToken.START_ARRAY);
					selectors = new ArrayList<>();
					while (parser.nextToken() != JsonToken.END_ARRAY) {
						expect(parser.currentToken() == JsonToken.VALUE_STRING);
						selectors.add(parser.getString());
					}
				}
				case "timeoutSeconds" -> {
					expect(value == JsonToken.VALUE_NUMBER_INT);
					timeoutSeconds = parser.getIntValue();
				}
				case "points" -> {
					expect(value == JsonToken.VALUE_NUMBER_INT);
					points = parser.getIntValue();
				}
				default -> expect(false);
			}
		}
		expect(id != null && selectors != null && timeoutSeconds != null && points != null);
		return new PlanSuite(id, selectors, timeoutSeconds, points);
	}

	private static void expect(boolean holds) {
		if (!holds) {
			throw new IllegalStateException("Las suites guardadas no tienen la forma esperada.");
		}
	}
}
