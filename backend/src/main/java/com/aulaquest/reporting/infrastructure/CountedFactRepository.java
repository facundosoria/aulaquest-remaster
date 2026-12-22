package com.aulaquest.reporting.infrastructure;

import java.util.UUID;

import com.aulaquest.reporting.domain.CountedFact;
import com.aulaquest.reporting.domain.port.CountedFacts;
import org.springframework.data.repository.Repository;

public interface CountedFactRepository extends Repository<CountedFact, UUID>, CountedFacts {
}
