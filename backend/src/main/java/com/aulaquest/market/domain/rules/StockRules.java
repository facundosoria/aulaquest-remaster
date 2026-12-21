package com.aulaquest.market.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * El stock de una oferta. {@code null} es sin límite. Como el viejo: vender baja lo disponible en uno
 * ({@code mkt/repositories/CourseCatalogOfferRepository.java:236-239}), y al editar el total no puede
 * quedar por debajo de lo vendido, y lo disponible es el total menos lo vendido
 * ({@code mkt/services/impl/CatalogOfferRules.java:104-111}).
 */
public final class StockRules {

	private StockRules() {
	}

	/** Sin unidades: tiene límite y le quedan 0. */
	public static boolean soldOut(Integer available) {
		return available != null && available <= 0;
	}

	/**
	 * Lo disponible después de vender una unidad.
	 *
	 * @throws IllegalStateException si está agotada: quien vende lo revisa antes, con la oferta bloqueada
	 */
	public static Integer takeOne(Integer available) {
		if (available == null) {
			return null;
		}
		if (soldOut(available)) {
			throw new IllegalStateException("La oferta está agotada: no se vende otra unidad");
		}
		return available - 1;
	}

	/**
	 * Lo disponible con un total nuevo.
	 *
	 * @param newTotal ya revisado por {@link OfferRules#totalStock}
	 * @throws ProblemException {@code validation-error} si el total queda por debajo de lo vendido
	 */
	public static int availableAfterEdit(int newTotal, int sold) {
		if (newTotal < sold) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El stock total no puede quedar por debajo de lo vendido (" + sold + ").");
		}
		return newTotal - sold;
	}
}
