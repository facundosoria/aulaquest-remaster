package com.aulaquest.practical.infrastructure;

import java.util.UUID;

import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.port.ReferenceRuns;
import org.springframework.data.repository.Repository;

public interface PracticalReferenceRunRepository extends Repository<ReferenceRun, UUID>, ReferenceRuns {
}
