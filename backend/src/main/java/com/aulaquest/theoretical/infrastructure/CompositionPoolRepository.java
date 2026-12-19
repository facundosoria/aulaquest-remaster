package com.aulaquest.theoretical.infrastructure;

import java.util.UUID;

import com.aulaquest.theoretical.domain.CompositionPool;
import com.aulaquest.theoretical.domain.port.CompositionPools;
import org.springframework.data.repository.Repository;

public interface CompositionPoolRepository extends Repository<CompositionPool, UUID>, CompositionPools {
}
