package com.aulaquest.theoretical.domain.rules;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Lo que ve el alumno de una pregunta: copia del {@code payload}, campo por campo, <b>solo</b> los de la
 * lista pública de su tipo, como el viejo ({@code th/services/impl/PublicPayload.java:10-16}, {@code :39-56}).
 * Es el único camino del {@code payload} hacia un alumno, y la firma no recibe la clave: no hay forma de
 * que la clave salga por acá ({@code PLAN.md} §11 n.º 153).
 *
 * <p>En emparejar y ordenar, la lista que se mezcla (la derecha, los elementos) sale en el orden guardado
 * para el intento ({@code displayOrder}).
 */
public final class PublicView {

	private PublicView() {
	}

	/**
	 * @param payload el guardado de la versión, ya revisado por {@link QuestionShapes}
	 * @param displayOrder los ids en el orden del intento, o {@code null} si el tipo no mezcla
	 */
	public static JsonNode of(QuestionType type, JsonNode payload, List<String> displayOrder) {
		ObjectNode view = Json.object();
		switch (type) {
			case MULTIPLE_CHOICE -> {
				view.set("options", items(payload.path("options"), null));
				view.put("multiple", payload.path("multiple").booleanValue(false));
			}
			case TRUE_FALSE, SHORT_ANSWER -> {
				// Nada público además del enunciado.
			}
			case NUMERIC -> {
				if (payload.path("unit").isString()) {
					view.put("unit", payload.path("unit").stringValue());
				}
			}
			case MATCHING -> {
				view.set("left", items(payload.path("left"), null));
				view.set("right", items(payload.path("right"), displayOrder));
			}
			case ORDERING -> view.set("items", items(payload.path("items"), displayOrder));
			case OPEN_ANSWER -> {
				if (payload.path("instructions").isString()) {
					view.put("instructions", payload.path("instructions").stringValue());
				}
			}
		}
		return view;
	}

	/** Cada elemento como {@code {id, text}} y nada más; en el orden dado, si hay uno. */
	private static ArrayNode items(JsonNode array, List<String> order) {
		Map<String, JsonNode> byId = new HashMap<>();
		for (JsonNode item : array) {
			byId.put(item.path("id").stringValue(""), item);
		}
		List<String> ids = order != null ? order : QuestionShapes.orderedIds(array);
		ArrayNode copy = Json.array();
		for (String id : ids) {
			JsonNode item = byId.get(id);
			if (item != null) {
				ObjectNode one = copy.addObject();
				one.put("id", id);
				one.put("text", item.path("text").stringValue(""));
			}
		}
		return copy;
	}
}
