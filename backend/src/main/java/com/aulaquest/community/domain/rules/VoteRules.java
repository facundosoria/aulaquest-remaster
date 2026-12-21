package com.aulaquest.community.domain.rules;

import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Un voto por persona, {@code +1} o {@code -1}, en una publicación o una respuesta. Repetir el mismo voto lo
 * retira; votar al revés lo invierte; el puntaje es la suma. Como el viejo
 * ({@code services/community/src/main/java/ar/edu/utn/frc/tup/p4/community/posts/services/VoteService.java}:
 * lo propio es {@code :216} y {@code :271}, lo bloqueado {@code :220} y {@code :275}, y qué deja un voto sobre el
 * anterior es {@code calculateTransition}, {@code :305-326}).
 */
public final class VoteRules {

	private VoteRules() {
	}

	/**
	 * Lo que deja un voto pedido sobre el que había.
	 *
	 * @param myVote el voto que queda: {@code 1}, {@code -1}, o {@code 0} si se retiró
	 * @param scoreDelta lo que cambia el puntaje
	 */
	public record Transition(int myVote, int scoreDelta) {

		/** Si el voto se retira: la fila del voto se borra. */
		public boolean removes() {
			return myVote == 0;
		}
	}

	/** {@code 1} o {@code -1}; cualquier otro valor (o ninguno) es 400. */
	public static int value(Integer requested) {
		if (requested == null || (requested != 1 && requested != -1)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El voto es 1 o -1.");
		}
		return requested;
	}

	/**
	 * @param current el voto que había: {@code 1}, {@code -1} o {@code 0} si no había
	 * @param requested {@code 1} o {@code -1}
	 */
	public static Transition apply(int current, int requested) {
		if (current == requested) {
			return new Transition(0, -current);
		}
		return new Transition(requested, requested - current);
	}

	/** No se vota lo propio: 409. */
	public static void requireNotOwn(UUID authorId, UUID voterId) {
		if (authorId.equals(voterId)) {
			throw new ProblemException(ProblemType.CONFLICT, "No se vota lo propio.");
		}
	}
}
