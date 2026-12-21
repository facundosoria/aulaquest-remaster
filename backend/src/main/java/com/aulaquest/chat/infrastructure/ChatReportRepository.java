package com.aulaquest.chat.infrastructure;

import java.util.UUID;

import com.aulaquest.chat.domain.Report;
import com.aulaquest.chat.domain.port.Reports;
import org.springframework.data.repository.Repository;

public interface ChatReportRepository extends Repository<Report, UUID>, Reports {
}
