package com.aulaquest.platform.spi.files;

import java.time.Instant;
import java.util.UUID;

/** Un archivo guardado, con la fecha en que se escribió. */
public record DiskFile(UUID id, Instant written) {
}
