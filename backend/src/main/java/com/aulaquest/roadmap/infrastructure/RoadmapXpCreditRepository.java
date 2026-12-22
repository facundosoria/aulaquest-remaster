package com.aulaquest.roadmap.infrastructure;

import java.util.UUID;

import com.aulaquest.roadmap.domain.XpCredit;
import com.aulaquest.roadmap.domain.port.XpCreditLedger;
import org.springframework.data.repository.Repository;

public interface RoadmapXpCreditRepository extends Repository<XpCredit, UUID>, XpCreditLedger {
}
