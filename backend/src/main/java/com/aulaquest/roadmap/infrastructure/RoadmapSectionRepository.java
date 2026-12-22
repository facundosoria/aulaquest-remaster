package com.aulaquest.roadmap.infrastructure;

import java.util.UUID;

import com.aulaquest.roadmap.domain.Section;
import com.aulaquest.roadmap.domain.port.Sections;
import org.springframework.data.repository.Repository;

public interface RoadmapSectionRepository extends Repository<Section, UUID>, Sections {
}
