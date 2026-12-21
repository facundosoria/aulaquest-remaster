package com.aulaquest.market.domain.rules;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Set;

import com.aulaquest.economy.spi.ChallengeScope;
import com.aulaquest.economy.spi.ConsumptionRule;

/**
 * Lo que hace el ítem de una oferta. Cada campo puede faltar ({@code null}): qué campos lleva cada tipo
 * lo dice {@link OfferRules#mechanics}.
 *
 * @param uses cargas de un escudo, o evaluaciones que dura un multiplicador
 * @param durationMinutes minutos que dura un multiplicador
 * @param multiplier de un multiplicador, con dos decimales
 * @param challengeScope en qué desafíos vale
 * @param usableInExams si vale en exámenes
 * @param consumptionRule si un multiplicador se gasta siempre o solo al aprobar
 * @param livesGranted vidas que suma una vida
 */
public record Mechanics(Integer uses, Integer durationMinutes, BigDecimal multiplier, ChallengeScope challengeScope,
		Boolean usableInExams, ConsumptionRule consumptionRule, Integer livesGranted) {

	/** Sin ningún campo: un pedido que no cambia la mecánica. */
	public static final Mechanics NONE = new Mechanics(null, null, null, null, null, null, null);

	/** Los campos que vienen con valor. */
	public Set<MechanicsField> present() {
		Set<MechanicsField> present = EnumSet.noneOf(MechanicsField.class);
		add(present, uses, MechanicsField.USES);
		add(present, durationMinutes, MechanicsField.DURATION_MINUTES);
		add(present, multiplier, MechanicsField.MULTIPLIER);
		add(present, challengeScope, MechanicsField.CHALLENGE_SCOPE);
		add(present, usableInExams, MechanicsField.USABLE_IN_EXAMS);
		add(present, consumptionRule, MechanicsField.CONSUMPTION_RULE);
		add(present, livesGranted, MechanicsField.LIVES_GRANTED);
		return present;
	}

	/** Cada campo de {@code over} que viene con valor reemplaza al de este. */
	Mechanics overriddenBy(Mechanics over) {
		return new Mechanics(pick(over.uses, uses), pick(over.durationMinutes, durationMinutes),
				pick(over.multiplier, multiplier), pick(over.challengeScope, challengeScope),
				pick(over.usableInExams, usableInExams), pick(over.consumptionRule, consumptionRule),
				pick(over.livesGranted, livesGranted));
	}

	Mechanics withUsage(Integer newUses, Integer newDuration) {
		return new Mechanics(newUses, newDuration, multiplier, challengeScope, usableInExams, consumptionRule,
				livesGranted);
	}

	private static <T> T pick(T over, T base) {
		return over != null ? over : base;
	}

	private static void add(Set<MechanicsField> present, Object value, MechanicsField field) {
		if (value != null) {
			present.add(field);
		}
	}
}
