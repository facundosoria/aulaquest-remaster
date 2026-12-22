package com.aulaquest.ai.infrastructure;

import java.util.UUID;

import com.aulaquest.ai.domain.UsageRecord;
import com.aulaquest.ai.domain.port.UsageRecords;
import org.springframework.data.repository.Repository;

public interface UsageRecordRepository extends Repository<UsageRecord, UUID>, UsageRecords {
}
