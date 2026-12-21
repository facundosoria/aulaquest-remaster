package com.aulaquest.market.domain.rules;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Los límites de una oferta, del viejo: nombre obligatorio de hasta 50 caracteres
 * ({@code mkt/dtos/manage/CatalogOfferPublishDto.java:77}, {@code mkt/models/CatalogOfferLimits.java:12});
 * descripción de hasta 500 ({@code CatalogOfferPublishDto.java:86}); precio entero de 1 a 999.999
 * ({@code :95-97}); stock sin límite o de 1 a 500 ({@code :107}); cargas y evaluaciones de 1 a 99,
 * duración de 1 a 20.160 minutos, vidas de 1 a 10 ({@code CatalogOfferLimits.java:17-37}) y multiplicador
 * de 1,10 a 10,00 ({@code mkt/dtos/manage/OfferConfigurationRequestDto.java:58-60}). {@code mkt/} es
 * {@code services/market/src/main/java/ar/edu/utn/frc/tup/p4/}.
 *
 * <p>La mecánica se revisa con la lista de los campos de cada tipo: un campo que no está en la lista de
 * ese tipo es 400 (en el viejo se ignoraba). Los textos se recortan y se cuentan en caracteres (puntos
 * de código), como cuenta {@code varchar(50)} en PostgreSQL: una sílaba hangul o un emoji es uno.
 */
public final class OfferRules {

	public static final int MAX_NAME = 50;
	public static final int MAX_DESCRIPTION = 500;
	public static final int MIN_PRICE = 1;
	public static final int MAX_PRICE = 999_999;
	public static final int MAX_STOCK = 500;
	public static final int MAX_USES = 99;
	public static final int MAX_DURATION_MINUTES = 20_160;
	public static final BigDecimal MIN_MULTIPLIER = new BigDecimal("1.10");
	public static final BigDecimal MAX_MULTIPLIER = new BigDecimal("10.00");
	public static final int MAX_LIVES = 10;

	private static final Set<MechanicsField> BOOST = EnumSet.of(MechanicsField.USES, MechanicsField.DURATION_MINUTES,
			MechanicsField.MULTIPLIER, MechanicsField.CHALLENGE_SCOPE, MechanicsField.USABLE_IN_EXAMS,
			MechanicsField.CONSUMPTION_RULE);

	/** Lo que lleva cada tipo; nada más. */
	private static final Map<ItemType, Set<MechanicsField>> ALLOWED = Map.of(
			ItemType.SHIELD, EnumSet.of(MechanicsField.USES, MechanicsField.CHALLENGE_SCOPE, MechanicsField.USABLE_IN_EXAMS),
			ItemType.BOOST_XP, BOOST,
			ItemType.BOOST_COINS, BOOST,
			ItemType.LIFE, EnumSet.of(MechanicsField.LIVES_GRANTED));

	private OfferRules() {
	}

	/** Los campos de mecánica que admite el tipo. */
	public static Set<MechanicsField> allowed(ItemType type) {
		return Set.copyOf(ALLOWED.get(type));
	}

	/** Obligatorio, recortado, de 1 a 50 caracteres. */
	public static String name(String raw) {
		String name = raw == null ? "" : raw.strip();
		if (name.isEmpty()) {
			throw invalid("Falta el nombre.");
		}
		if (length(name) > MAX_NAME) {
			throw invalid("El nombre tiene como mucho " + MAX_NAME + " caracteres.");
		}
		return name;
	}

	/** Opcional, recortada, de hasta 500 caracteres; vacía es sin descripción. */
	public static String description(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String description = raw.strip();
		if (length(description) > MAX_DESCRIPTION) {
			throw invalid("La descripción tiene como mucho " + MAX_DESCRIPTION + " caracteres.");
		}
		return description;
	}

	/** Obligatorio, de 1 a 999.999 monedas. */
	public static int price(Integer price) {
		if (price == null) {
			throw invalid("Falta el precio.");
		}
		if (price < MIN_PRICE || price > MAX_PRICE) {
			throw invalid("El precio va de " + MIN_PRICE + " a " + MAX_PRICE + " monedas.");
		}
		return price;
	}

	/** {@code null} es sin límite; si no, de 1 a 500 unidades. */
	public static Integer totalStock(Integer totalStock) {
		if (totalStock != null && (totalStock < 1 || totalStock > MAX_STOCK)) {
			throw invalid("El stock va de 1 a " + MAX_STOCK + " unidades, o sin límite.");
		}
		return totalStock;
	}

	/** {@code null} es sin vencimiento; si no, tiene que estar en el futuro. */
	public static Instant expiresAt(Instant expiresAt, Instant now) {
		if (expiresAt != null && !expiresAt.isAfter(now)) {
			throw invalid("El vencimiento tiene que estar en el futuro.");
		}
		return expiresAt;
	}

	/**
	 * La mecánica que queda: {@code base} (la de la plantilla al publicar, la de la oferta al editar) con
	 * lo que pide {@code requested} encima. En un multiplicador, pedir evaluaciones saca la duración de la
	 * base y al revés; pedir las dos cosas es 400.
	 *
	 * @throws ProblemException {@code validation-error} si pide un campo que no es del tipo, si falta uno
	 *     obligatorio o si alguno está fuera de su rango
	 */
	public static Mechanics mechanics(ItemType type, Mechanics base, Mechanics requested) {
		Set<MechanicsField> notAllowed = requested.present();
		notAllowed.removeAll(ALLOWED.get(type));
		if (!notAllowed.isEmpty()) {
			throw invalid("Una oferta de tipo " + type + " no lleva "
					+ notAllowed.stream().map(MechanicsField::apiName).sorted().collect(Collectors.joining(", ")) + ".");
		}
		Mechanics merged = base.overriddenBy(requested);
		if (type.isBoost()) {
			if (requested.uses() != null && requested.durationMinutes() != null) {
				throw invalid("Un multiplicador dura un tiempo o una cantidad de evaluaciones, no las dos cosas.");
			}
			if (requested.uses() != null) {
				merged = merged.withUsage(requested.uses(), null);
			} else if (requested.durationMinutes() != null) {
				merged = merged.withUsage(null, requested.durationMinutes());
			}
		}
		return switch (type) {
			case SHIELD -> shield(merged);
			case BOOST_XP, BOOST_COINS -> boost(merged);
			case LIFE -> life(merged);
		};
	}

	/**
	 * Por qué no se puede comprar ahora, en este orden: desactivada, vencida, agotada. Vacío si se puede.
	 *
	 * @param availableStock {@code null} es sin límite
	 */
	public static Optional<UnavailableReason> unavailable(boolean active, Instant expiresAt, Integer availableStock,
			Instant now) {
		if (!active) {
			return Optional.of(UnavailableReason.INACTIVE);
		}
		if (expiresAt != null && !now.isBefore(expiresAt)) {
			return Optional.of(UnavailableReason.EXPIRED);
		}
		if (StockRules.soldOut(availableStock)) {
			return Optional.of(UnavailableReason.SOLD_OUT);
		}
		return Optional.empty();
	}

	private static Mechanics shield(Mechanics m) {
		uses(m.uses(), "Las cargas de un escudo");
		requireScopeAndExams(m);
		return new Mechanics(m.uses(), null, null, m.challengeScope(), m.usableInExams(), null, null);
	}

	private static Mechanics boost(Mechanics m) {
		if ((m.uses() == null) == (m.durationMinutes() == null)) {
			throw invalid("Un multiplicador dura un tiempo o una cantidad de evaluaciones, no las dos cosas ni ninguna.");
		}
		if (m.uses() != null) {
			uses(m.uses(), "Las evaluaciones de un multiplicador");
		}
		Integer duration = m.durationMinutes();
		if (duration != null && (duration < 1 || duration > MAX_DURATION_MINUTES)) {
			throw invalid("La duración va de 1 a " + MAX_DURATION_MINUTES + " minutos.");
		}
		BigDecimal multiplier = multiplier(m.multiplier());
		requireScopeAndExams(m);
		return new Mechanics(m.uses(), duration, multiplier, m.challengeScope(), m.usableInExams(), m.consumptionRule(),
				null);
	}

	private static Mechanics life(Mechanics m) {
		Integer lives = m.livesGranted();
		if (lives == null || lives < 1 || lives > MAX_LIVES) {
			throw invalid("Una vida suma de 1 a " + MAX_LIVES + " vidas.");
		}
		return new Mechanics(null, null, null, null, null, null, lives);
	}

	private static void uses(Integer uses, String what) {
		if (uses == null || uses < 1 || uses > MAX_USES) {
			throw invalid(what + " van de 1 a " + MAX_USES + ".");
		}
	}

	private static BigDecimal multiplier(BigDecimal value) {
		if (value == null || value.stripTrailingZeros().scale() > 2 || value.compareTo(MIN_MULTIPLIER) < 0
				|| value.compareTo(MAX_MULTIPLIER) > 0) {
			throw invalid("El multiplicador va de 1,10 a 10,00, con dos decimales.");
		}
		return value.setScale(2);
	}

	private static void requireScopeAndExams(Mechanics m) {
		if (m.challengeScope() == null) {
			throw invalid("Falta en qué desafíos vale.");
		}
		if (m.usableInExams() == null) {
			throw invalid("Falta si vale en exámenes.");
		}
	}

	private static int length(String text) {
		return text.codePointCount(0, text.length());
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}
}
