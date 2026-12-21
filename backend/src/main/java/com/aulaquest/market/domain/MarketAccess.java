package com.aulaquest.market.domain;

import java.util.Optional;
import java.util.Set;

import com.aulaquest.courses.spi.StaffRole;

import static com.aulaquest.market.domain.MarketPermissions.OFFERS_MANAGE_ALL;
import static com.aulaquest.market.domain.MarketPermissions.OFFERS_READ;
import static com.aulaquest.market.domain.MarketPermissions.OFFERS_WRITE;
import static com.aulaquest.market.domain.MarketPermissions.ORDERS_PURCHASE;
import static com.aulaquest.market.domain.MarketPermissions.ORDERS_SELF;
import static com.aulaquest.market.domain.MarketPermissions.STORE_READ;
import static com.aulaquest.market.domain.MarketPermissions.TEMPLATES_READ;

/**
 * Qué puede hacer alguien con la tienda de una cohorte. Es la única regla de acceso de {@code market}:
 * cada método exige el permiso de la acción <em>y</em> el alcance (un papel en la cohorte, ser alumno
 * validado, o el permiso sobre toda la organización).
 *
 * <p>Como el viejo: el administrador manejaba la tienda de cualquier cohorte sin asignación
 * ({@code mkt/services/impl/CourseCatalogManageServiceImpl.java:89}); el docente y el gestor
 * necesitaban papel, con escritura para cambiar ({@code mkt/services/impl/CourseMembershipServiceImpl.java:107-119},
 * {@code mkt/services/impl/ProfessorCohortRule.java:32-38}); la tienda la veían el administrador sin
 * inscripción y los demás solo inscriptos ({@code mkt/services/impl/StorefrontCatalogServiceImpl.java:65-72});
 * comprar pedía la inscripción ({@code mkt/services/impl/PurchaseValidationServiceImpl.java:94-97}).
 *
 * @param role su papel en la cohorte, si la da
 * @param validatedStudent si la cursa (inscripción validada y sin retirar)
 * @param permissions los de su sesión
 */
public record MarketAccess(Optional<StaffRole> role, boolean validatedStudent, Set<String> permissions) {

	public MarketAccess {
		permissions = Set.copyOf(permissions);
	}

	/** Las plantillas: administrador, gestor y docente, sin mirar cohortes. */
	public static boolean canSeeTemplates(Set<String> permissions) {
		return permissions.contains(TEMPLATES_READ);
	}

	/** Las compras propias: el alumno, aunque ya no curse. */
	public static boolean canSeeOwnOrders(Set<String> permissions) {
		return permissions.contains(ORDERS_SELF);
	}

	/** Las ofertas de la cohorte, también las inactivas: cualquier papel, también solo lectura, o el administrador. */
	public boolean canSeeOffers() {
		return (has(OFFERS_READ) && role.isPresent()) || has(OFFERS_MANAGE_ALL);
	}

	/** Publicar y editar: papel de gestor o docente, o el administrador. */
	public boolean canWriteOffers() {
		return (has(OFFERS_WRITE) && role.map(StaffRole::canWrite).orElse(false)) || has(OFFERS_MANAGE_ALL);
	}

	/** La tienda: el alumno que cursa la cohorte, o el administrador. */
	public boolean canSeeStore() {
		return (has(STORE_READ) && validatedStudent) || has(OFFERS_MANAGE_ALL);
	}

	/** Comprar: solo el alumno que cursa la cohorte, aunque el permiso lo tengan también el administrador y el gestor. */
	public boolean canPurchase() {
		return has(ORDERS_PURCHASE) && validatedStudent;
	}

	private boolean has(String permission) {
		return permissions.contains(permission);
	}
}
