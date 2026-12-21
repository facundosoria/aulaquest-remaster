package com.aulaquest.roadmap.infrastructure;

import java.util.UUID;

import com.aulaquest.roadmap.domain.Node;
import com.aulaquest.roadmap.domain.port.Nodes;
import org.springframework.data.repository.Repository;

public interface RoadmapNodeRepository extends Repository<Node, UUID>, Nodes {
}
