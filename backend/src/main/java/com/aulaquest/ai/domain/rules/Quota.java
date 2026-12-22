package com.aulaquest.ai.domain.rules;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

/**
 * La cuenta de un contador del día: antes de llamar se reserva lo que el pedido puede gastar y después se ajusta
 * con lo que se gastó, o se libera. Acá está toda la aritmética; quien la usa tiene la fila bloqueada.
 *
 * <p>Lo gastado más lo reservado más el pedido no pasa el tope: justo en el tope entra, uno más no. El ajuste
 * anota lo que informó el proveedor aunque sea más que lo reservado.
 */
public final class Quota {

	/** Caracteres por token de la estimación de la entrada (sin tokenizador). */
	private static final int CHARS_PER_TOKEN = 3;

	/** Llamadas, tokens y costo: lo gastado, lo reservado o lo que pide un pedido. */
	public record Amount(int calls, long tokens, BigDecimal cost) {

		public static final Amount ZERO = new Amount(0, 0, BigDecimal.ZERO);

		public Amount {
			Objects.requireNonNull(cost, "Falta el costo");
			if (calls < 0 || tokens < 0 || cost.signum() < 0) {
				throw new IllegalStateException("Un contador no queda en negativo");
			}
		}

		Amount plus(Amount other) {
			return new Amount(Math.addExact(calls, other.calls), Math.addExact(tokens, other.tokens),
					cost.add(other.cost));
		}

		Amount minus(Amount other) {
			return new Amount(calls - other.calls, tokens - other.tokens, cost.subtract(other.cost));
		}
	}

	/** @param cost {@code null} es sin tope de costo (el contador de un usuario) */
	public record Limits(int calls, long tokens, BigDecimal cost) {

		boolean admit(Amount total) {
			return total.calls() <= calls && total.tokens() <= tokens
					&& (cost == null || total.cost().compareTo(cost) <= 0);
		}
	}

	/** Lo gastado y lo reservado de un contador. */
	public record Counter(Amount spent, Amount reserved) {
	}

	private Quota() {
	}

	/** @return el contador con la reserva hecha, o vacío si el pedido pasaría un tope */
	public static Optional<Counter> reserve(Counter counter, Amount request, Limits limits) {
		Amount reserved = counter.reserved().plus(request);
		return limits.admit(counter.spent().plus(reserved))
				? Optional.of(new Counter(counter.spent(), reserved))
				: Optional.empty();
	}

	/** Cambia una reserva por lo que se gastó. */
	public static Counter settle(Counter counter, Amount reservation, Amount actual) {
		return new Counter(counter.spent().plus(actual), counter.reserved().minus(reservation));
	}

	/** Devuelve una reserva sin gastar nada. */
	public static Counter release(Counter counter, Amount reservation) {
		return new Counter(counter.spent(), counter.reserved().minus(reservation));
	}

	/** Los tokens que se calculan para la entrada: sus caracteres (code points) sobre 3, hacia arriba. */
	public static long estimateInputTokens(PromptAssembler.Prompt prompt) {
		long chars = prompt.instruction().codePointCount(0, prompt.instruction().length());
		for (PromptMessage message : prompt.messages()) {
			chars += message.text().codePointCount(0, message.text().length());
		}
		return (chars + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN;
	}

	/**
	 * Lo que se reserva para la entrada: la estimación más un token por cada byte UTF-8 de los caracteres que no son
	 * ASCII. Un tokenizador por bytes (los de los proveedores OpenAI-compatibles) no saca más de un token por byte,
	 * así que lo que no es ASCII (emojis, otros alfabetos) no queda corto. El ASCII sigue a 3 caracteres por token,
	 * que es una estimación y no una cota: el texto corriente da unos 4, pero símbolos sueltos pueden dar 1.
	 */
	public static long reservedInputTokens(PromptAssembler.Prompt prompt) {
		long nonAscii = nonAsciiBytes(prompt.instruction());
		for (PromptMessage message : prompt.messages()) {
			nonAscii += nonAsciiBytes(message.text());
		}
		return estimateInputTokens(prompt) + nonAscii;
	}

	private static long nonAsciiBytes(String text) {
		return text.codePoints().filter(code -> code >= 0x80)
				.map(code -> code < 0x800 ? 2 : code < 0x10000 ? 3 : 4).asLongStream().sum();
	}
}
