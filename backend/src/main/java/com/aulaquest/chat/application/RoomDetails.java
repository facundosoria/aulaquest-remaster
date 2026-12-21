package com.aulaquest.chat.application;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.chat.domain.RoomKind;
import com.aulaquest.chat.domain.rules.ReadOnlyReason;

/**
 * Una sala vista por quien pide: lo que puede hacer en ella y lo que le falta leer.
 *
 * @param cohortId la cohorte de una sala de cohorte; nulo en un directo
 * @param title el nombre de la cohorte, o el de la otra cuenta en un directo
 * @param peer la otra cuenta de un directo; nulo en una sala de cohorte
 * @param readOnlyReason por qué no escribe, si es miembro; nulo si escribe o si no tiene lugar (el administrador)
 */
public record RoomDetails(UUID id, RoomKind kind, UUID cohortId, String title, Person peer, boolean canWrite,
		ReadOnlyReason readOnlyReason, boolean canModerate, long lastSeq, long lastReadSeq, long unread,
		Instant lastMessageAt) {

	/** Una cuenta con su nombre; los nombres son nulos si la cuenta ya no existe. */
	public record Person(UUID id, String firstNames, String lastNames) {
	}
}
