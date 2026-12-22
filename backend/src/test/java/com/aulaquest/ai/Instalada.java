package com.aulaquest.ai;

import java.time.Clock;

import com.aulaquest.ai.api.SettingsController;
import com.aulaquest.ai.api.TutorController;
import com.aulaquest.ai.application.SettingsService;
import com.aulaquest.ai.application.TutorService;
import com.aulaquest.ai.domain.port.AiInstallation;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.TutorMessages;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.identity.spi.AccountDirectory;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Durante un test, los controllers de la aplicación atienden como en una instalación con otro proveedor: la API, la
 * seguridad y el manejador de errores son los de siempre, sin abrir otro contexto de Spring. La puerta es propia,
 * así que las fallas no le tocan el cortacircuitos a la del contexto. Al cerrar, todo vuelve a como estaba.
 */
final class Instalada implements AutoCloseable {

	private final Object tutorController;
	private final Object settingsController;
	private final Object tutor;
	private final Object settings;

	Instalada(ApplicationContext context, ModelProvider provider, AiInstallation installation) {
		OrgSettings rows = context.getBean(OrgSettings.class);
		QuotaCounters counters = context.getBean(QuotaCounters.class);
		PlatformTransactionManager transactions = context.getBean(PlatformTransactionManager.class);
		Clock clock = context.getBean(Clock.class);
		SettingsService ownSettings = new SettingsService(rows, installation, provider, transactions, clock);
		TutorService ownTutor = new TutorService(context.getBean(AttemptDirectory.class),
				context.getBean(AttemptLocks.class), context.getBean(ChallengeDirectory.class),
				context.getBean(CohortRoster.class), context.getBean(AccountDirectory.class), ownSettings,
				new Puerta(rows, counters, context.getBean(UsageRecords.class), transactions)
						.con(provider, clock, installation),
				context.getBean(TutorMessages.class), counters, transactions, clock);
		tutorController = AopTestUtils.getUltimateTargetObject(context.getBean(TutorController.class));
		settingsController = AopTestUtils.getUltimateTargetObject(context.getBean(SettingsController.class));
		tutor = ReflectionTestUtils.getField(tutorController, "tutor");
		settings = ReflectionTestUtils.getField(settingsController, "settings");
		ReflectionTestUtils.setField(tutorController, "tutor", ownTutor);
		ReflectionTestUtils.setField(settingsController, "settings", ownSettings);
	}

	@Override
	public void close() {
		ReflectionTestUtils.setField(tutorController, "tutor", tutor);
		ReflectionTestUtils.setField(settingsController, "settings", settings);
	}
}
