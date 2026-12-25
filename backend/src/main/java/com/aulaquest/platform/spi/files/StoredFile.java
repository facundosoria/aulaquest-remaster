package com.aulaquest.platform.spi.files;

import java.util.UUID;

/** @param sha256 en hexadecimal */
public record StoredFile(UUID id, long size, String sha256) {
}
