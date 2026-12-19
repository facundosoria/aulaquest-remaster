package com.aulaquest.administration.infrastructure;

import java.util.UUID;

import com.aulaquest.administration.domain.ParameterValue;
import com.aulaquest.administration.domain.port.ParameterValues;
import org.springframework.data.repository.Repository;

public interface ParameterValueRepository extends Repository<ParameterValue, UUID>, ParameterValues {
}
