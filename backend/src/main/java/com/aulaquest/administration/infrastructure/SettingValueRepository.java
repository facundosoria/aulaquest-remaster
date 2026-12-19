package com.aulaquest.administration.infrastructure;

import java.util.UUID;

import com.aulaquest.administration.domain.SettingValue;
import com.aulaquest.administration.domain.port.SettingValues;
import org.springframework.data.repository.Repository;

public interface SettingValueRepository extends Repository<SettingValue, UUID>, SettingValues {
}
