package com.aulaquest.notifications.api.dto;

/** Cuántos avisos cambiaron a leídos: los que ya estaban leídos no cuentan. */
public record ReadAllResponse(int updated) {
}
