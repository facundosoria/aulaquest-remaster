package com.aulaquest.courses.spi;

import java.util.UUID;

/** Una cuenta que da una cohorte, con su papel en ella. */
public record StaffMember(UUID accountId, StaffRole role) {
}
