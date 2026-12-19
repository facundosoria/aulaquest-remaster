package com.aulaquest.platform.spi.mail;

/** Un correo de texto. Las plantillas con diseño llegan con el módulo de notificaciones. */
public record Mail(String to, String subject, String text) {
}
