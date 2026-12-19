package com.aulaquest.platform.infrastructure.persistence;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.platform.spi.tenant.TenantScope;
import org.hibernate.cfg.MultiTenancySettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.stereotype.Component;

/**
 * Le dice a Hibernate para qué organización corre cada transacción. Con eso las entities con
 * {@code @TenantId} se filtran y se guardan solas.
 */
@Component
public class TenantResolver implements CurrentTenantIdentifierResolver<UUID>, HibernatePropertiesCustomizer {

	/** Sin organización no se ve ninguna fila: ninguna tiene este valor. */
	static final UUID NO_TENANT = new UUID(0, 0);

	@Override
	public UUID resolveCurrentTenantIdentifier() {
		return TenantScope.current().orElse(NO_TENANT);
	}

	@Override
	public boolean validateExistingCurrentSessions() {
		return false;
	}

	@Override
	public void customize(Map<String, Object> hibernateProperties) {
		hibernateProperties.put(MultiTenancySettings.MULTI_TENANT_IDENTIFIER_RESOLVER, this);
	}
}
