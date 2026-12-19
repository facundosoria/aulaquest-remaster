package com.aulaquest.reporting.infrastructure;

import java.util.UUID;

import com.aulaquest.reporting.domain.AlertThreshold;
import com.aulaquest.reporting.domain.port.AlertThresholds;
import org.springframework.data.repository.Repository;

public interface AlertThresholdRepository extends Repository<AlertThreshold, UUID>, AlertThresholds {
}
