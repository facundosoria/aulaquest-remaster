package com.aulaquest.practical.application;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;

/**
 * A dónde va el administrador a instalar la App, y hasta cuándo sirve.
 *
 * @param browserToken lo que va en la cookie del navegador que lo pidió, y en ningún otro lado
 * @param validFor cuánto dura el flujo: lo que dura la cookie
 */
public record ConnectionLink(URI installUrl, Instant expiresAt, String browserToken, Duration validFor) {
}
