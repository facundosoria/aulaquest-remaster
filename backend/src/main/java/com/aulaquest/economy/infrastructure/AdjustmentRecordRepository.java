package com.aulaquest.economy.infrastructure;

import java.util.UUID;

import com.aulaquest.economy.domain.AdjustmentRecord;
import com.aulaquest.economy.domain.port.AdjustmentRecords;
import org.springframework.data.repository.Repository;

public interface AdjustmentRecordRepository extends Repository<AdjustmentRecord, UUID>, AdjustmentRecords {
}
