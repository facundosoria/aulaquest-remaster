package com.aulaquest.chat.api.dto;

import java.util.UUID;

/** Con quién abrir un directo: la otra cuenta. Quién es quien lo abre sale de la sesión. */
public record OpenDirectRequest(UUID peerId) {
}
