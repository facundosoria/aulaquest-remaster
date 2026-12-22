package com.aulaquest.practical.application;

import java.net.URI;
import java.time.Instant;

/** A dónde va el administrador a instalar la App, y hasta cuándo sirve. */
public record ConnectionLink(URI installUrl, Instant expiresAt) {
}
