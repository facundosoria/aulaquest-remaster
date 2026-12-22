package com.aulaquest.ai.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Arma lo que sale hacia el proveedor con las piezas de un pedido: la instrucción fija de la función, el contexto
 * y los turnos. El contexto y los turnos pasan por {@link Redactor}; la instrucción es un texto del código. No hay
 * pieza para un dato de una persona: {@link PersonData} solo sirve para sacarlo del resto.
 *
 * <p>Los topes del pedido: hasta 10 textos de contexto de hasta 4.000 caracteres y hasta 13 turnos de hasta 8.000,
 * contados en code points; el último turno es de la persona. Pasarse es un error de quien llama. Salen los últimos
 * 6 turnos anteriores y el de la persona.
 */
public final class PromptAssembler {

	public static final int MAX_CONTEXT_ITEMS = 10;
	public static final int MAX_CONTEXT_LENGTH = 4_000;
	public static final int MAX_TURNS = 13;
	public static final int MAX_TURN_LENGTH = 8_000;
	public static final int HISTORY_SENT = 6;

	/** Lo que sale: la instrucción, con el contexto al final, y los mensajes en orden. */
	public record Prompt(String instruction, List<PromptMessage> messages) {
		public Prompt {
			messages = List.copyOf(messages);
		}
	}

	private PromptAssembler() {
	}

	/** @throws IllegalArgumentException si falta la instrucción o el pedido pasa un tope */
	public static Prompt assemble(String instruction, List<String> context, List<PromptMessage> turns,
			PersonData person) {
		Objects.requireNonNull(context, "Falta el contexto (puede ir vacío)");
		Objects.requireNonNull(turns, "Faltan los turnos");
		require(instruction != null && !instruction.isBlank(), "Falta la instrucción de la función");
		require(context.size() <= MAX_CONTEXT_ITEMS, "Demasiados textos de contexto");
		context.forEach(text -> require(text != null && length(text) <= MAX_CONTEXT_LENGTH,
				"Un texto de contexto falta o pasa el tope"));
		require(!turns.isEmpty() && turns.size() <= MAX_TURNS, "La cantidad de turnos no está en el tope");
		turns.forEach(turn -> require(turn != null && length(turn.text()) <= MAX_TURN_LENGTH,
				"Un turno falta o pasa el tope"));
		require(turns.getLast().role() == PromptMessage.Role.PERSON, "El último turno es el de la persona");

		Redactor redactor = new Redactor(person);
		StringBuilder system = new StringBuilder(instruction);
		if (!context.isEmpty()) {
			system.append("\n\nContexto:");
			// Un texto de contexto es un renglón: lo que trae no arma líneas propias en la instrucción.
			context.forEach(text -> system.append('\n').append(redactor.redact(ReplyCleaner.oneLine(text))));
		}
		List<PromptMessage> messages = new ArrayList<>();
		for (PromptMessage turn : turns.subList(Math.max(0, turns.size() - HISTORY_SENT - 1), turns.size())) {
			messages.add(new PromptMessage(turn.role(), redactor.redact(turn.text())));
		}
		return new Prompt(system.toString(), messages);
	}

	private static int length(String text) {
		return text.codePointCount(0, text.length());
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalArgumentException(message);
		}
	}
}
