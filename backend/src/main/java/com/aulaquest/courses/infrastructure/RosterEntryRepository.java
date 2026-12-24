package com.aulaquest.courses.infrastructure;

import java.util.UUID;

import com.aulaquest.courses.domain.RosterEntry;
import com.aulaquest.courses.domain.port.RosterEntries;
import org.springframework.data.repository.Repository;

public interface RosterEntryRepository extends Repository<RosterEntry, UUID>, RosterEntries {
}
