package com.aulaquest.courses.infrastructure;

import java.util.UUID;

import com.aulaquest.courses.domain.Cohort;
import com.aulaquest.courses.domain.port.Cohorts;
import org.springframework.data.repository.Repository;

public interface CohortRepository extends Repository<Cohort, UUID>, Cohorts {
}
