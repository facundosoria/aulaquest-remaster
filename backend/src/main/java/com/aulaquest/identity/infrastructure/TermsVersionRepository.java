package com.aulaquest.identity.infrastructure;

import java.util.UUID;

import com.aulaquest.identity.domain.TermsVersion;
import com.aulaquest.identity.domain.port.TermsVersions;
import org.springframework.data.repository.Repository;

public interface TermsVersionRepository extends Repository<TermsVersion, UUID>, TermsVersions {
}
