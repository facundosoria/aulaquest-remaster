package com.aulaquest.identity.infrastructure;

import java.util.UUID;

import com.aulaquest.identity.domain.TermsDraft;
import com.aulaquest.identity.domain.port.TermsDrafts;
import org.springframework.data.repository.Repository;

public interface TermsDraftRepository extends Repository<TermsDraft, UUID>, TermsDrafts {
}
