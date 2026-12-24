package com.aulaquest.challenges.infrastructure;

import java.util.UUID;

import com.aulaquest.challenges.domain.GradeRevision;
import com.aulaquest.challenges.domain.port.GradeRevisions;
import org.springframework.data.repository.Repository;

public interface GradeRevisionRepository extends Repository<GradeRevision, UUID>, GradeRevisions {
}
