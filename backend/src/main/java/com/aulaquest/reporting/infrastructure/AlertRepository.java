package com.aulaquest.reporting.infrastructure;

import java.util.UUID;

import com.aulaquest.reporting.domain.Alert;
import com.aulaquest.reporting.domain.port.Alerts;
import org.springframework.data.repository.Repository;

public interface AlertRepository extends Repository<Alert, UUID>, Alerts {
}
