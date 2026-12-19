package com.aulaquest.administration.infrastructure;

import com.aulaquest.administration.domain.ParameterDefinition;
import com.aulaquest.administration.domain.port.ParameterDefinitions;
import org.springframework.data.repository.Repository;

public interface ParameterDefinitionRepository extends Repository<ParameterDefinition, String>, ParameterDefinitions {
}
