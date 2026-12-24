package com.aulaquest.courses.domain;

import java.util.UUID;

import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.StaffRole;

/** Una asignación, con el estado de su cohorte. */
public record StaffAssignment(UUID accountId, StaffRole role, CohortStatus cohortStatus) {
}
