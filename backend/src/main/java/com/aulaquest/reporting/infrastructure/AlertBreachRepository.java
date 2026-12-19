package com.aulaquest.reporting.infrastructure;

import java.util.UUID;

import com.aulaquest.reporting.domain.AlertBreach;
import com.aulaquest.reporting.domain.port.AlertBreaches;
import org.springframework.data.repository.Repository;

public interface AlertBreachRepository extends Repository<AlertBreach, UUID>, AlertBreaches {
}
