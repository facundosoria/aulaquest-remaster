package com.aulaquest.market.infrastructure;

import java.util.Set;

import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Component;

import static com.aulaquest.market.domain.MarketPermissions.OFFERS_MANAGE_ALL;
import static com.aulaquest.market.domain.MarketPermissions.OFFERS_READ;
import static com.aulaquest.market.domain.MarketPermissions.OFFERS_WRITE;
import static com.aulaquest.market.domain.MarketPermissions.ORDERS_PURCHASE;
import static com.aulaquest.market.domain.MarketPermissions.ORDERS_SELF;
import static com.aulaquest.market.domain.MarketPermissions.STORE_READ;
import static com.aulaquest.market.domain.MarketPermissions.TEMPLATES_READ;

/**
 * Los permisos de {@code market} por rol, del catálogo viejo ({@code platform/registry/services.yml:2778-2952}):
 * plantillas y ofertas, el administrador, el gestor y el docente (filtradas por papel); el administrador,
 * en cualquier cohorte; la tienda y comprar, el administrador, el gestor y el alumno (filtradas: alumno
 * validado); las compras propias, el alumno.
 */
@Component
class MarketPermissionGrants implements PermissionGrants {

	@Override
	public Set<String> forRole(String role) {
		return switch (role) {
			case "ADMIN" -> Set.of(TEMPLATES_READ, OFFERS_READ, OFFERS_WRITE, OFFERS_MANAGE_ALL, STORE_READ, ORDERS_PURCHASE);
			case "GESTOR" -> Set.of(TEMPLATES_READ, OFFERS_READ, OFFERS_WRITE, STORE_READ, ORDERS_PURCHASE);
			case "PROFESSOR" -> Set.of(TEMPLATES_READ, OFFERS_READ, OFFERS_WRITE);
			case "STUDENT" -> Set.of(STORE_READ, ORDERS_PURCHASE, ORDERS_SELF);
			default -> Set.of();
		};
	}
}
