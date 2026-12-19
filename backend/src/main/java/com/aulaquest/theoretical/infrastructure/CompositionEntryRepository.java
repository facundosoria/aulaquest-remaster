package com.aulaquest.theoretical.infrastructure;

import java.util.UUID;

import com.aulaquest.theoretical.domain.CompositionEntry;
import com.aulaquest.theoretical.domain.port.CompositionEntries;
import org.springframework.data.repository.Repository;

public interface CompositionEntryRepository extends Repository<CompositionEntry, UUID>, CompositionEntries {
}
