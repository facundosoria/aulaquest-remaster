package com.aulaquest.economy.infrastructure;

import java.util.UUID;

import com.aulaquest.economy.domain.LifeRecoveryRecord;
import com.aulaquest.economy.domain.port.LifeRecoveryRecords;
import org.springframework.data.repository.Repository;

public interface LifeRecoveryRecordRepository extends Repository<LifeRecoveryRecord, UUID>, LifeRecoveryRecords {
}
