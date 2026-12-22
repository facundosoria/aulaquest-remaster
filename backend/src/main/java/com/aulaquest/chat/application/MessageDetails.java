package com.aulaquest.chat.application;

import java.time.Instant;
import java.util.UUID;

/**
 * Un mensaje visto por quien pide. {@code body} es texto plano: quien lo muestra lo trata como texto, no como HTML ni
 * como Markdown. Un mensaje oculto lo ven entero sus moderadores y su autor; para los demás {@code body} es nulo.
 */
public record MessageDetails(UUID id, long seq, RoomDetails.Person author, String body, boolean hidden, Instant sentAt) {
}
