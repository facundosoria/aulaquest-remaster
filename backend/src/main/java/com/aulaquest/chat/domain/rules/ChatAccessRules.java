package com.aulaquest.chat.domain.rules;

import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.StaffRole;

/**
 * Qué puede hacer una cuenta en una sala, a partir de lo que {@code courses} y el bloqueo dicen en el momento del
 * pedido. Es la parte pura de {@code application/ChatAccess}, que es el único que pregunta.
 *
 * <p>Sala de la cohorte ({@code spec.md}, "Sala de la cohorte" y "Quién puede qué"):
 * <ul>
 *   <li>Una cohorte inexistente, de otra organización o dada de baja es 404 para cualquiera, también para el
 *       administrador.</li>
 *   <li>Son miembros los alumnos validados y quien tiene un papel en la cohorte (gestor, docente o docente de solo
 *       lectura). En borrador solo la ve su personal (y el administrador): una cuenta sin lugar, 403.</li>
 *   <li>Los miembros leen; escriben mientras la cohorte no está archivada (en borrador, el personal: es la sala
 *       que el docente arma antes de empezar, como el viejo, {@code services/notifications/notificaciones/src/main/java/com/utn/socialnotifications/chat/service/ConversationService.java:595-599});
 *       archivada se lee y no se escribe ({@link ReadOnlyReason#COHORT_ARCHIVED}).</li>
 *   <li>Modera el gestor y el docente de la cohorte, no el de solo lectura, y el administrador. El administrador
 *       lee la sala aunque no sea miembro, para moderar; no escribe en ella (no tiene lugar: su escritura es 403,
 *       sin motivo de solo lectura).</li>
 * </ul>
 *
 * <p>Directo ({@code spec.md}, "Mensaje directo" y "Bloqueo"): solo lo ven sus dos cuentas, para cualquier otra
 * (también el administrador) es 404. Se lee siempre; se escribe mientras compartan una cohorte activa y ninguna
 * haya bloqueado a la otra. Si no, el motivo es {@link ReadOnlyReason#NO_SHARED_ACTIVE_COHORT} y, si comparten
 * cohorte activa y hay un bloqueo, {@link ReadOnlyReason#BLOCKED}: cuando faltan las dos cosas se dice la primera,
 * que no cuenta nada del bloqueo. Nadie modera un directo.
 */
public final class ChatAccessRules {

	private ChatAccessRules() {
	}

	/** Lo que decide la regla. */
	public enum Outcome {
		/** Puede leer. */
		OK,
		/** La sala no existe para quien pide: 404. */
		NOT_FOUND,
		/** Existe pero no es de quien pide: 403. */
		FORBIDDEN
	}

	/**
	 * @param outcome si lee, o por qué no
	 * @param canWrite si escribe (solo con {@link Outcome#OK})
	 * @param readOnlyReason por qué no escribe, si lo sabe quien lee; vacío para quien no tiene lugar en la sala
	 * @param canModerate si modera (solo con {@link Outcome#OK})
	 */
	public record Access(Outcome outcome, boolean canWrite, ReadOnlyReason readOnlyReason, boolean canModerate) {

		static final Access NOT_FOUND = new Access(Outcome.NOT_FOUND, false, null, false);
		static final Access FORBIDDEN = new Access(Outcome.FORBIDDEN, false, null, false);

		public boolean canRead() {
			return outcome == Outcome.OK;
		}

		/**
		 * Si tiene lugar en la sala: puede escribir o la ve de solo lectura por un motivo. El administrador que la
		 * lee para moderar sin ser miembro no tiene lugar.
		 */
		public boolean isMember() {
			return canWrite || readOnlyReason != null;
		}
	}

	/**
	 * La sala de una cohorte.
	 *
	 * @param status el estado de la cohorte, o {@code null} si no existe, es de otra organización o está dada de baja
	 * @param role su papel en la cohorte, o {@code null} si no tiene
	 * @param validatedStudent si la cursa (inscripción validada y sin retirar)
	 * @param oversee si es el administrador de la organización ({@code chat.moderation.all})
	 */
	public static Access cohortRoom(CohortStatus status, StaffRole role, boolean validatedStudent, boolean oversee) {
		if (status == null) {
			return Access.NOT_FOUND;
		}
		boolean staff = role != null;
		boolean member = staff || (validatedStudent && status != CohortStatus.DRAFT);
		if (!member && !oversee) {
			return Access.FORBIDDEN;
		}
		boolean moderate = oversee || role == StaffRole.GESTOR || role == StaffRole.PROFESSOR;
		if (!member) {
			return new Access(Outcome.OK, false, null, moderate);
		}
		if (status == CohortStatus.ARCHIVED) {
			return new Access(Outcome.OK, false, ReadOnlyReason.COHORT_ARCHIVED, moderate);
		}
		return new Access(Outcome.OK, true, null, moderate);
	}

	/**
	 * Un directo.
	 *
	 * @param participant si es una de las dos cuentas
	 * @param sharesActiveCohort si las dos comparten una cohorte activa (cada una, alumno validado o con papel)
	 * @param blocked si alguna de las dos bloqueó a la otra
	 */
	public static Access direct(boolean participant, boolean sharesActiveCohort, boolean blocked) {
		if (!participant) {
			return Access.NOT_FOUND;
		}
		if (!sharesActiveCohort) {
			return new Access(Outcome.OK, false, ReadOnlyReason.NO_SHARED_ACTIVE_COHORT, false);
		}
		if (blocked) {
			return new Access(Outcome.OK, false, ReadOnlyReason.BLOCKED, false);
		}
		return new Access(Outcome.OK, true, null, false);
	}
}
