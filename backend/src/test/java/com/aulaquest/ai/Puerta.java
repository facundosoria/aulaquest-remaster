package com.aulaquest.ai;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.aulaquest.ai.application.Gateway;
import com.aulaquest.ai.application.InstructionCatalog;
import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.port.AiInstallation;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.ai.domain.rules.RetryPolicy;
import com.aulaquest.ai.spi.AiActor;
import com.aulaquest.ai.spi.AiFunction;
import com.aulaquest.ai.spi.AiReply;
import com.aulaquest.ai.spi.AiRequest;
import com.aulaquest.ai.spi.AiTurn;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Arma una puerta propia para un test sobre los repositorios y la base reales: con su proveedor, su reloj, su
 * cortacircuitos y sus valores de instalación. Así una falla programada no le abre el cortacircuitos a la puerta
 * del contexto, que usan los demás tests.
 */
final class Puerta {

	/** El reloj que mueve el test. */
	static final class Reloj extends Clock {

		private volatile Instant now;

		Reloj(String start) {
			now = Instant.parse(start);
		}

		void advance(Duration time) {
			now = now.plus(time);
		}

		@Override
		public Instant instant() {
			return now;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}
	}

	record Instalacion(String model, BigDecimal usdPer1kTokens, int maxOutputTokens, Duration tutorTimeout,
			RetryPolicy retryPolicy, int breakerMinCalls, int breakerFailureRate, Duration breakerOpenWait,
			int maxConcurrentCalls, int maxUserFailures, Duration userFailureWindow) implements AiInstallation {

		@Override
		public AiOrgSettings.Limits ceilings() {
			return new AiOrgSettings.Limits(20_000, 20_000_000, new BigDecimal("50"), 200, 600_000, 100);
		}

		static Instalacion dePrueba() {
			return new Instalacion("modelo-inventado", new BigDecimal("0.0006"), 512, Duration.ofSeconds(6),
					new RetryPolicy(3, Duration.ofMillis(1)), 5, 50, Duration.ofSeconds(30), 20, 5, Duration.ofMinutes(10));
		}

		Instalacion conTarifa(String usd) {
			return new Instalacion(model, new BigDecimal(usd), maxOutputTokens, tutorTimeout, retryPolicy,
					breakerMinCalls, breakerFailureRate, breakerOpenWait, maxConcurrentCalls, maxUserFailures,
					userFailureWindow);
		}
	}

	private final OrgSettings settings;
	private final QuotaCounters counters;
	private final UsageRecords usage;
	private final PlatformTransactionManager transactions;

	@Autowired
	Puerta(OrgSettings settings, QuotaCounters counters, UsageRecords usage, PlatformTransactionManager transactions) {
		this.settings = settings;
		this.counters = counters;
		this.usage = usage;
		this.transactions = transactions;
	}

	Gateway con(ModelProvider provider, Clock clock) {
		return con(provider, clock, Instalacion.dePrueba());
	}

	Gateway con(ModelProvider provider, Clock clock, AiInstallation installation) {
		return new Gateway(provider, installation, settings, counters, usage, transactions, clock);
	}

	/** Una organización nueva con la IA y el tutor prendidos, con los topes de fábrica. */
	UUID organizacion() {
		return organizacion(AiOrgSettings.FACTORY);
	}

	UUID organizacion(AiOrgSettings.Limits limits) {
		UUID organization = UUID.randomUUID();
		ajustes(organization, true, true, limits);
		return organization;
	}

	/** Deja los ajustes de una organización sin fila. */
	void ajustes(UUID organization, boolean enabled, boolean tutorEnabled, AiOrgSettings.Limits limits) {
		TenantScope.run(organization, () -> settings.saveAndFlush(
				new AiOrgSettings(enabled, tutorEnabled, limits, UUID.randomUUID(), Instant.now())));
	}

	static AiRequest pregunta(String text) {
		return new AiRequest(AiFunction.TUTOR, InstructionCatalog.TUTOR, List.of("Un desafío inventado"),
				List.of(new AiTurn(AiTurn.Role.PERSON, text)), null);
	}

	static AiReply pedir(Gateway gateway, UUID organization, UUID account) {
		return TenantScope.call(organization,
				() -> gateway.complete(new AiActor(account), pregunta("¿Cómo recorro la lista?")));
	}
}
