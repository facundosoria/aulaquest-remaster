package com.aulaquest.challenges.infrastructure;

import java.util.UUID;

import com.aulaquest.challenges.domain.ChallengeVersion;
import com.aulaquest.challenges.domain.port.ChallengeVersions;
import org.springframework.data.repository.Repository;

public interface ChallengeVersionRepository extends Repository<ChallengeVersion, UUID>, ChallengeVersions {
}
