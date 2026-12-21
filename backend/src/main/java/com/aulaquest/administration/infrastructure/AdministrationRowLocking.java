package com.aulaquest.administration.infrastructure;

import java.util.Optional;

import com.aulaquest.administration.domain.ParameterValue;
import com.aulaquest.administration.domain.SettingValue;
import com.aulaquest.administration.domain.port.RowLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

/**
 * Bloquea con la consulta del repositorio (que filtra por organización) y después relee la fila: si ya estaba
 * cargada en la transacción, Hibernate devuelve esa instancia con lo que tenía antes de esperar el bloqueo, y
 * {@code refresh} la pisa con lo que hay en la base. Como {@code economy.AccountLocking}.
 */
@Component
class AdministrationRowLocking implements RowLocks {

	private final ParameterValueRepository parameters;
	private final SettingValueRepository settings;
	private final EntityManager entityManager;

	AdministrationRowLocking(ParameterValueRepository parameters, SettingValueRepository settings,
			EntityManager entityManager) {
		this.parameters = parameters;
		this.settings = settings;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<ParameterValue> lockParameter(String key) {
		return parameters.findForUpdateByKey(key).map(this::reread);
	}

	@Override
	public Optional<SettingValue> lockSetting(String key) {
		return settings.findForUpdateByKey(key).map(this::reread);
	}

	private <T> T reread(T locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
