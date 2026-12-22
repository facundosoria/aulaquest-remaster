package com.aulaquest.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.ai.domain.QuotaCounter;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.rules.Quota;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** La fila del contador: una por día aunque no tenga cuenta, y bloqueada y releída para quien la va a cambiar. */
@IntegrationTest
class ContadoresDeCupoIT {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 21);
	private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");
	private static final Quota.Limits LIMITS = new Quota.Limits(10, 1_000, null);
	private static final Quota.Amount ONE = new Quota.Amount(1, 1, BigDecimal.ZERO);

	private final QuotaCounters counters;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	private final EntityManager entityManager;

	@Autowired
	ContadoresDeCupoIT(QuotaCounters counters, EntityManager entityManager, JdbcTemplate jdbc,
			PlatformTransactionManager transactions) {
		this.counters = counters;
		this.entityManager = entityManager;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void la_organizacion_tiene_un_solo_contador_por_dia() {
		UUID organization = UUID.randomUUID();
		String insert = "INSERT INTO ai_quota_counter VALUES (?, ?, ?, 'ORG', NULL, 0, 0, 0, 0, 0, 0, now())";
		jdbc.update(insert, UUID.randomUUID(), organization, DAY);

		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), organization, DAY))
				.hasMessageContaining("ai_quota_counter_key");
	}

	@Test
	void sin_transaccion_no_hay_bloqueo_y_se_rechaza() {
		assertThatThrownBy(() -> TenantScope.call(UUID.randomUUID(), () -> counters.lockOrganization(DAY, NOW)))
				.isInstanceOf(IllegalTransactionStateException.class);
	}

	/** El segundo espera al primero y lee lo que el primero dejó, aunque ya tuviera la fila cargada. */
	@Test
	void quien_bloquea_despues_espera_y_relee_la_fila() throws Exception {
		UUID organization = UUID.randomUUID();
		UUID account = UUID.randomUUID();
		reserve(organization, account);

		try (ExecutorService second = Executors.newSingleThreadExecutor()) {
			Future<Integer> waiting = TenantScope.call(organization, () -> transaction.execute(status -> {
				QuotaCounter first = counters.lockUser(DAY, account, NOW);
				first.reserve(ONE, LIMITS, NOW);
				Future<Integer> other = second.submit(() -> reserve(organization, account));
				waitUntilBlocked();
				return other;
			}));

			assertThat(waiting.get(10, TimeUnit.SECONDS)).isEqualTo(3);
		}
	}

	private int reserve(UUID organization, UUID account) {
		return TenantScope.call(organization, () -> transaction.execute(status -> {
			// Ya cargado en la transacción antes de bloquear: el bloqueo tiene que releerlo igual.
			entityManager.createQuery("select c from AiQuotaCounter c where c.accountId = :account", QuotaCounter.class)
					.setParameter("account", account)
					.getResultList();
			QuotaCounter counter = counters.lockUser(DAY, account, NOW);
			counter.reserve(ONE, LIMITS, NOW);
			return counter.counter().reserved().calls();
		}));
	}

	/**
	 * Mira desde adentro de la transacción del primero, donde PostgreSQL deja fija la primera lectura de
	 * {@code pg_stat_activity}: por eso la descarta antes de cada una.
	 */
	private void waitUntilBlocked() {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (jdbc.queryForObject("SELECT COUNT(*) FROM (SELECT pg_stat_clear_snapshot()) c, pg_stat_activity"
				+ " WHERE datname = current_database() AND wait_event_type = 'Lock'"
				+ " AND query ILIKE '%ai_quota_counter%'", Integer.class) == 0) {
			assertThat(Instant.now()).as("el segundo tiene que quedar esperando la fila").isBefore(deadline);
			Thread.onSpinWait();
		}
	}
}
