package com.aulaquest.administration.infrastructure;

import java.util.UUID;

import com.aulaquest.administration.domain.ParameterChange;
import com.aulaquest.administration.domain.port.ParameterChanges;
import org.springframework.data.repository.Repository;

public interface ParameterChangeRepository extends Repository<ParameterChange, UUID>, ParameterChanges {
}
