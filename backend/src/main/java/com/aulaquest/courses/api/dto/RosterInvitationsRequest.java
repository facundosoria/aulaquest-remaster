package com.aulaquest.courses.api.dto;

import java.util.List;
import java.util.UUID;

/** @param entryIds las filas a invitar; sin ellas, todas las que nunca se invitaron */
public record RosterInvitationsRequest(List<UUID> entryIds) {
}
