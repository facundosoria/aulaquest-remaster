package com.aulaquest.identity.infrastructure;

import java.util.UUID;

import com.aulaquest.identity.domain.TermsAcceptance;
import com.aulaquest.identity.domain.port.TermsAcceptances;
import org.springframework.data.repository.Repository;

public interface TermsAcceptanceRepository extends Repository<TermsAcceptance, UUID>, TermsAcceptances {
}
