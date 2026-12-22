package com.aulaquest.ai.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.port.AiInstallation;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Los ajustes de IA de la organización del hilo. Cambiarlos reemplaza todo, con la fila bloqueada: sin el
 * bloqueo, un cambio que dejara la fila igual a como la leyó (mismos valores, autor y hora) no escribiría nada y
 * quedaría lo que otro guardó en el medio.
 */
@Service
public class SettingsService {

	private final OrgSettings settings;
	private final AiInstallation installation;
	private final ModelProvider provider;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public SettingsService(OrgSettings settings, AiInstallation installation, ModelProvider provider,
			PlatformTransactionManager transactions, Clock clock) {
		this.settings = settings;
		this.installation = installation;
		this.provider = provider;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/** Sin fila: apagada, con los valores de fábrica. */
	public SettingsView get() {
		AiOrgSettings own = settings.findFirstBy().orElse(null);
		return own == null
				? view(false, false, AiOrgSettings.FACTORY)
				: view(own.enabled(), own.tutorEnabled(), own.limits());
	}

	/** @throws ProblemException {@code validation-error} si falta un campo o un tope no está de 0 a su techo */
	public SettingsView update(UUID actor, SettingsInput input) {
		AiOrgSettings.Limits limits = validate(input);
		try {
			return save(actor, input, limits);
		} catch (DataIntegrityViolationException createdByAnother) {
			// Dos primeros cambios a la vez: la fila ya existe.
			return save(actor, input, limits);
		}
	}

	private SettingsView save(UUID actor, SettingsInput input, AiOrgSettings.Limits limits) {
		return transaction.execute(status -> {
			AiOrgSettings own = settings.findForUpdateBy().orElse(null);
			if (own == null) {
				own = new AiOrgSettings(input.enabled(), input.tutorEnabled(), limits, actor, clock.instant());
			} else {
				own.change(input.enabled(), input.tutorEnabled(), limits, actor, clock.instant());
			}
			settings.saveAndFlush(own);
			return view(own.enabled(), own.tutorEnabled(), own.limits());
		});
	}

	private SettingsView view(boolean enabled, boolean tutorEnabled, AiOrgSettings.Limits limits) {
		AiOrgSettings.Limits ceilings = installation.ceilings();
		return new SettingsView(enabled, tutorEnabled, limits.cappedAt(ceilings), provider.id(), installation.model(),
				ceilings);
	}

	private AiOrgSettings.Limits validate(SettingsInput input) {
		AiOrgSettings.Limits ceilings = installation.ceilings();
		Map<String, String> errors = new LinkedHashMap<>();
		if (input.enabled() == null) {
			errors.put("enabled", "Falta.");
		}
		if (input.tutorEnabled() == null) {
			errors.put("tutorEnabled", "Falta.");
		}
		whole(errors, "orgDailyCalls", input.orgDailyCalls(), ceilings.orgDailyCalls());
		whole(errors, "orgDailyTokens", input.orgDailyTokens(), ceilings.orgDailyTokens());
		whole(errors, "userDailyCalls", input.userDailyCalls(), ceilings.userDailyCalls());
		whole(errors, "userDailyTokens", input.userDailyTokens(), ceilings.userDailyTokens());
		whole(errors, "tutorMessagesPerChallenge", input.tutorMessagesPerChallenge(),
				ceilings.tutorMessagesPerChallenge());
		BigDecimal cost = input.orgDailyCostUsd();
		if (cost == null || cost.signum() < 0 || cost.compareTo(ceilings.orgDailyCostUsd()) > 0
				|| cost.stripTrailingZeros().scale() > 2) {
			errors.put("limits.orgDailyCostUsd",
					"De 0 a " + ceilings.orgDailyCostUsd().toPlainString() + ", con dos decimales como mucho.");
		}
		if (!errors.isEmpty()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Los ajustes de IA tienen campos inválidos.",
					Map.of("errors", errors));
		}
		return new AiOrgSettings.Limits(input.orgDailyCalls(), input.orgDailyTokens(), cost.setScale(2),
				input.userDailyCalls(), input.userDailyTokens(), input.tutorMessagesPerChallenge());
	}

	private static void whole(Map<String, String> errors, String field, Number value, long ceiling) {
		if (value == null || value.longValue() < 0 || value.longValue() > ceiling) {
			errors.put("limits." + field, "Un entero de 0 a " + ceiling + ".");
		}
	}
}
