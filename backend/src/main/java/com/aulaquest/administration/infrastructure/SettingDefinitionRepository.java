package com.aulaquest.administration.infrastructure;

import com.aulaquest.administration.domain.SettingDefinition;
import com.aulaquest.administration.domain.port.SettingDefinitions;
import org.springframework.data.repository.Repository;

public interface SettingDefinitionRepository extends Repository<SettingDefinition, String>, SettingDefinitions {
}
