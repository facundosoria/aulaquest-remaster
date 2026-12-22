package com.aulaquest.roadmap.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Lee una regla de desbloqueo con la <b>lista de lo permitido</b> ({@code AGENTS.md}, "Cómo se trabaja" n.º 7). Es
 * el único punto por donde entra una regla, la que llega en un pedido y la que se lee de la base:
 *
 * <ul>
 *   <li>la raíz es un grupo: un objeto con {@code op} ({@code "AND"} u {@code "OR"}, en mayúsculas), {@code operands}
 *       (una lista) y, si pide XP, {@code minXp} (un entero);</li>
 *   <li>un operando es otro grupo o una hoja: un objeto con <b>una sola</b> clave, {@code node} o {@code section},
 *       cuyo valor es un id en su forma canónica de 36 caracteres;</li>
 *   <li>cualquier otra cosa (un campo de más, un tipo equivocado, {@code node} y {@code section} juntos, un
 *       {@code op} desconocido, una XP con decimales o entre comillas) es 400 {@code validation-error}.</li>
 *   <li>una clave repetida en un mismo objeto también es 400: la regla se lee con {@link #readTree}, que no se queda
 *       con la última como el lector de Jackson (si no, la lista de lo permitido no vería la primera). Lo usan el
 *       pedido ({@code api.dto.RuleJson}) y la regla guardada ({@link #read}).</li>
 * </ul>
 *
 * <p>Después de leerla, la regla pasa por {@link RuleLimits}. Para no recorrer de más algo armado para colgar al
 * servidor, la lectura corta apenas pasa la profundidad o los operandos por grupo.
 */
public final class RuleParser {

	private static final Set<String> GROUP_FIELDS = Set.of("op", "minXp", "operands");
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private RuleParser() {
	}

	/** Lee y revisa una regla; {@code null} o {@code null} de JSON es "sin regla" ({@code null}). */
	public static Rule.Group parse(JsonNode json) {
		if (json == null || json.isNull() || json.isMissingNode()) {
			return null;
		}
		return RuleLimits.check(group(json, 1));
	}

	/** La regla guardada en la base, leída por el mismo camino. */
	public static Rule.Group read(String stored) {
		if (stored == null) {
			return null;
		}
		try (JsonParser parser = JSON.createParser(stored)) {
			return parse(readTree(parser));
		}
	}

	/**
	 * Arma el árbol JSON del valor en el que está (o al que entra) el lector, como el de Jackson, pero una clave
	 * repetida en un mismo objeto es 400 {@code validation-error}. La profundidad la cortan los topes del lector.
	 */
	public static JsonNode readTree(JsonParser parser) {
		JsonToken token = parser.currentToken() == null ? parser.nextToken() : parser.currentToken();
		if (token == null) {
			throw RuleLimits.invalid("La regla está vacía.");
		}
		return tree(parser, token);
	}

	private static JsonNode tree(JsonParser parser, JsonToken token) {
		JsonNodeFactory nodes = JsonNodeFactory.instance;
		return switch (token) {
			case START_OBJECT -> {
				ObjectNode object = nodes.objectNode();
				for (JsonToken next = parser.nextToken(); next != JsonToken.END_OBJECT; next = parser.nextToken()) {
					String name = parser.currentName();
					if (object.has(name)) {
						throw RuleLimits.invalid("La regla repite la clave " + quoted(name) + " en un mismo objeto.");
					}
					object.set(name, tree(parser, parser.nextToken()));
				}
				yield object;
			}
			case START_ARRAY -> {
				ArrayNode array = nodes.arrayNode();
				for (JsonToken next = parser.nextToken(); next != JsonToken.END_ARRAY; next = parser.nextToken()) {
					array.add(tree(parser, next));
				}
				yield array;
			}
			case VALUE_STRING -> nodes.stringNode(parser.getString());
			case VALUE_NUMBER_INT -> switch (parser.getNumberType()) {
				case INT -> nodes.numberNode(parser.getIntValue());
				case LONG -> nodes.numberNode(parser.getLongValue());
				default -> nodes.numberNode(parser.getBigIntegerValue());
			};
			case VALUE_NUMBER_FLOAT -> nodes.numberNode(parser.getDoubleValue());
			case VALUE_TRUE -> nodes.booleanNode(true);
			case VALUE_FALSE -> nodes.booleanNode(false);
			case VALUE_NULL -> nodes.nullNode();
			default -> throw RuleLimits.invalid("La regla no es JSON válido.");
		};
	}

	/** La forma normalizada que se guarda y se muestra: {@code op}, {@code minXp} si pide, {@code operands}. */
	public static ObjectNode toJson(Rule.Group group) {
		ObjectNode node = JsonNodeFactory.instance.objectNode();
		node.put("op", group.op().name());
		if (group.minXp() != null) {
			node.put("minXp", group.minXp());
		}
		ArrayNode operands = node.putArray("operands");
		for (Rule operand : group.operands()) {
			switch (operand) {
				case Rule.Group inner -> operands.add(toJson(inner));
				case Rule.NodeLeaf leaf -> operands.addObject().put("node", leaf.nodeId().toString());
				case Rule.SectionLeaf leaf -> operands.addObject().put("section", leaf.sectionId().toString());
			}
		}
		return node;
	}

	/** El texto que va a la columna {@code jsonb}, o {@code null} sin regla. */
	public static String write(Rule.Group group) {
		return group == null ? null : JSON.writeValueAsString(toJson(group));
	}

	private static Rule.Group group(JsonNode json, int depth) {
		if (depth > RuleLimits.MAX_DEPTH) {
			throw RuleLimits.invalid("Una regla tiene como mucho " + RuleLimits.MAX_DEPTH + " niveles de grupos.");
		}
		if (!json.isObject()) {
			throw RuleLimits.invalid("Un grupo de la regla es un objeto con op y operands.");
		}
		for (String field : json.propertyNames()) {
			if (!GROUP_FIELDS.contains(field)) {
				throw RuleLimits.invalid("Un grupo de la regla no lleva el campo " + quoted(field) + ".");
			}
		}
		Rule.Op op = op(json.get("op"));
		Long minXp = minXp(json.get("minXp"));
		JsonNode operands = json.get("operands");
		if (operands == null || !operands.isArray()) {
			throw RuleLimits.invalid("Un grupo de la regla lleva operands, una lista.");
		}
		if (operands.size() > RuleLimits.MAX_OPERANDS) {
			throw RuleLimits.invalid("Un grupo tiene como mucho " + RuleLimits.MAX_OPERANDS + " operandos.");
		}
		List<Rule> parsed = new ArrayList<>();
		for (JsonNode operand : operands) {
			parsed.add(operand(operand, depth));
		}
		return new Rule.Group(op, minXp, parsed);
	}

	private static Rule operand(JsonNode json, int depth) {
		if (!json.isObject()) {
			throw RuleLimits.invalid("Un operando de la regla es un grupo, {\"node\": id} o {\"section\": id}.");
		}
		if (json.has("op") || json.has("operands") || json.has("minXp")) {
			return group(json, depth + 1);
		}
		if (json.size() != 1) {
			throw RuleLimits.invalid("Una hoja de la regla lleva solo node o solo section.");
		}
		if (json.has("node")) {
			return new Rule.NodeLeaf(id(json.get("node")));
		}
		if (json.has("section")) {
			return new Rule.SectionLeaf(id(json.get("section")));
		}
		throw RuleLimits.invalid("Una hoja de la regla lleva solo node o solo section.");
	}

	private static Rule.Op op(JsonNode json) {
		if (json != null && json.isString()) {
			for (Rule.Op op : Rule.Op.values()) {
				if (op.name().equals(json.stringValue())) {
					return op;
				}
			}
		}
		throw RuleLimits.invalid("El op de un grupo es \"AND\" u \"OR\".");
	}

	private static Long minXp(JsonNode json) {
		if (json == null || json.isNull()) {
			return null;
		}
		if (!json.isIntegralNumber() || !json.canConvertToLong()) {
			throw RuleLimits.invalid("La XP mínima es un número entero.");
		}
		return json.longValue();
	}

	private static UUID id(JsonNode json) {
		if (json != null && json.isString() && json.stringValue().length() == 36) {
			try {
				UUID id = UUID.fromString(json.stringValue());
				if (id.toString().equalsIgnoreCase(json.stringValue())) {
					return id;
				}
			} catch (IllegalArgumentException notAnId) {
				// Cae al 400 de abajo.
			}
		}
		throw RuleLimits.invalid("Una hoja de la regla nombra un id de 36 caracteres.");
	}

	/** El nombre de un campo desconocido, cortado: entra de afuera y vuelve en el detalle del error. */
	private static String quoted(String field) {
		String shown = field.codePointCount(0, field.length()) > 40
				? field.substring(0, field.offsetByCodePoints(0, 40)) + "…" : field;
		return "\"" + shown + "\"";
	}
}
