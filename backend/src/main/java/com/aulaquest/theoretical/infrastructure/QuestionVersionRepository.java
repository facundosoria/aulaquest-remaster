package com.aulaquest.theoretical.infrastructure;

import java.util.UUID;

import com.aulaquest.theoretical.domain.QuestionVersion;
import com.aulaquest.theoretical.domain.port.QuestionVersions;
import org.springframework.data.repository.Repository;

public interface QuestionVersionRepository extends Repository<QuestionVersion, UUID>, QuestionVersions {
}
