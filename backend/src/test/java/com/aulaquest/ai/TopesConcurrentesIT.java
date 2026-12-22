package com.aulaquest.ai;

import static com.aulaquest.ai.Puerta.pedir;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import com.aulaquest.ai.application.Gateway;
import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.ai.spi.AiProblem;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.ScriptedModelProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Criterio 10 y las carreras de la reserva, con transacciones reales: el test toma la fila por la que compiten,
 * espera a que los pedidos queden trabados en la base y recién ahí la suelta. Cada pedido entra por una puerta
 * distinta: la puerta ya frena en memoria el segundo de una persona, y acá se prueba la base.
 */
@IntegrationTest
class TopesConcurrentesIT {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 22);

	private final Puerta puerta;
	private final QuotaCounters counters;
	private final TransactionTemplate transaction;
	private final JdbcTemplate jdbc;
	private final Puerta.Reloj clock = new Puerta.Reloj("2026-12-22T23:59:59Z");
	private final UUID account = UUID.randomUUID();

	@Autowired
	TopesConcurrentesIT(OrgSettings settings, QuotaCounters counters, UsageRecords usage,
			PlatformTransactionManager transactions, JdbcTemplate jdbc) {
		this.puerta = new Puerta(settings, counters, usage, transactions);
		this.counters = counters;
		this.transaction = new TransactionTemplate(transactions);
		this.jdbc = jdbc;
	}

	/** Al alumno le queda un mensaje y manda dos a la vez. */
	@Test
	void con_un_mensaje_libre_y_dos_a_la_vez_pasa_uno_solo() throws Exception {
		UUID school = puerta.organizacion(limits(100, 2));
		pedir(gate(), school, account);

		List<String> results = atOnce(school, List.of(gate(), gate()),
				now -> counters.lockOrganization(DAY, now), () -> { });

		assertThat(results).containsExactlyInAnyOrder("ok", "ai-quota-exceeded");
		assertThat(counter(school, "USER")).containsEntry("calls", 2).containsEntry("reserved_calls", 0);
		assertThat(counter(school, "ORG")).containsEntry("calls", 2).containsEntry("reserved_calls", 0);
	}

	/** Sin contadores todavía, los dos intentan crear el de la organización: el que pierde vuelve a empezar. */
	@Test
	void los_dos_primeros_pedidos_del_dia_a_la_vez_no_pasan_el_tope() throws Exception {
		UUID school = puerta.organizacion(limits(1, 10));

		List<String> results = atOnce(school, List.of(gate(), gate()),
				now -> counters.lockOrganization(DAY, now), () -> { });

		assertThat(results).containsExactlyInAnyOrder("ok", "ai-quota-exceeded");
		assertThat(counter(school, "ORG")).containsEntry("calls", 1);
	}

	/** La hora se toma con el bloqueo ya tenido: quien esperó hasta el otro día gasta el cupo del otro día. */
	@Test
	void quien_espera_el_bloqueo_mas_alla_de_medianoche_reserva_en_el_dia_nuevo() throws Exception {
		UUID school = puerta.organizacion(limits(100, 2));
		pedir(gate(), school, account);

		List<String> results = atOnce(school, List.of(gate()),
				now -> counters.lockOrganization(DAY, now), () -> clock.advance(Duration.ofSeconds(2)));

		assertThat(results).containsExactly("ok");
		assertThat(jdbc.queryForList("SELECT day::text || ' ' || calls || ' ' || reserved_calls FROM ai_quota_counter"
				+ " WHERE organization_id = ? AND scope = 'USER' ORDER BY day", String.class, school))
				.containsExactly("2026-12-22 1 0", "2026-12-23 1 0");
		assertThat(jdbc.queryForList("SELECT day::text FROM ai_usage WHERE organization_id = ? ORDER BY day",
				String.class, school)).containsExactly("2026-12-22", "2026-12-23");
	}

	/** Lo que se cambia en los ajustes mientras se espera la fila se ve: se leen con los contadores bloqueados. */
	@Test
	void apagar_la_ia_mientras_un_pedido_espera_el_bloqueo_lo_rechaza() throws Exception {
		UUID school = puerta.organizacion(limits(100, 10));
		pedir(gate(), school, account);

		List<String> results = atOnce(school, List.of(gate()), now -> counters.lockOrganization(DAY, now),
				// En otro hilo: así se confirma ya, fuera de la transacción que tiene la fila.
				() -> CompletableFuture.runAsync(
						() -> jdbc.update("UPDATE ai_org_settings SET enabled = false WHERE organization_id = ?",
								school))
						.join());

		assertThat(results).containsExactly("ai-disabled");
	}

	private Gateway gate() {
		return puerta.con(new ScriptedModelProvider(), clock);
	}

	private List<String> atOnce(UUID school, List<Gateway> gateways, Consumer<Instant> lock, Runnable beforeRelease)
			throws Exception {
		int requests = gateways.size();
		try (ExecutorService threads = Executors.newFixedThreadPool(requests)) {
			List<Future<String>> running = TenantScope.call(school, () -> transaction.execute(status -> {
				lock.accept(clock.instant());
				List<Future<String>> started = new ArrayList<>();
				for (Gateway gateway : gateways) {
					started.add(threads.submit(() -> result(gateway, school)));
				}
				waitUntilBlocked(requests);
				beforeRelease.run();
				return started;
			}));
			List<String> results = new ArrayList<>();
			for (Future<String> one : running) {
				results.add(one.get(20, TimeUnit.SECONDS));
			}
			return results;
		}
	}

	private String result(Gateway gateway, UUID school) {
		try {
			pedir(gateway, school, account);
			return "ok";
		} catch (ProblemException rejected) {
			return rejected.type() == AiProblem.AI_QUOTA_EXCEEDED ? "ai-quota-exceeded" : rejected.type().code();
		}
	}

	/** Mira desde la transacción que tiene la fila, donde hay que descartar la foto de {@code pg_stat_activity}. */
	private void waitUntilBlocked(int requests) {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (jdbc.queryForObject("SELECT COUNT(*) FROM (SELECT pg_stat_clear_snapshot()) c, pg_stat_activity"
				+ " WHERE datname = current_database() AND wait_event_type = 'Lock'"
				+ " AND query ILIKE '%ai_quota_counter%'", Integer.class) < requests) {
			assertThat(Instant.now()).as("los pedidos tienen que quedar esperando la fila").isBefore(deadline);
			Thread.onSpinWait();
		}
	}

	private Map<String, Object> counter(UUID school, String scope) {
		return jdbc.queryForMap("SELECT * FROM ai_quota_counter WHERE organization_id = ? AND scope = ?", school, scope);
	}

	private static AiOrgSettings.Limits limits(int orgCalls, int userCalls) {
		return new AiOrgSettings.Limits(orgCalls, 1_000_000, new BigDecimal("50"), userCalls, 100_000, 15);
	}
}
