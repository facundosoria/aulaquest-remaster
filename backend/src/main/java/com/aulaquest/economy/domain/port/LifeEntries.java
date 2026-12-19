package com.aulaquest.economy.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.LifeEntry;
import com.aulaquest.economy.domain.LifeEntryType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** El libro de vidas de la organización del hilo. Solo se agrega. */
public interface LifeEntries {

	LifeEntry saveAndFlush(LifeEntry entry);

	Optional<LifeEntry> findByAccountIdAndTypeAndReferenceId(UUID accountId, LifeEntryType type, UUID referenceId);

	Page<LifeEntry> findByAccountId(UUID accountId, Pageable pageable);
}
