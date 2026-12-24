package com.aulaquest.market;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.aulaquest.market.domain.rules.ItemType;
import com.aulaquest.market.domain.rules.SellableTypes;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * En los tests se venden los cuatro tipos, para seguir probando la entrega de ítems; en las organizaciones que un test
 * marque vale la lista de producción.
 */
@TestConfiguration(proxyBeanMethods = false)
public class SellableTestBeans {

	@Bean
	Lista listaDeVentaDePrueba() {
		return new Lista();
	}

	static final class Lista implements SellableTypes {

		private final Set<UUID> conLaDeProduccion = ConcurrentHashMap.newKeySet();

		void usarLaDeProduccion(UUID organizationId) {
			conLaDeProduccion.add(organizationId);
		}

		@Override
		public Set<ItemType> get() {
			return TenantScope.current().filter(conLaDeProduccion::contains).isPresent() ? SellableTypes.WITH_EFFECT.get()
					: EnumSet.allOf(ItemType.class);
		}
	}
}
