package com.aulaquest.ai;

import static com.aulaquest.ai.Puerta.pedir;
import static com.aulaquest.ai.Puerta.pregunta;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import com.aulaquest.ai.application.Gateway;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.ModelPrompt;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.ai.spi.AiActor;
import com.aulaquest.ai.spi.AiGateway;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.ScriptedModelProvider;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Criterio 15 y lo que lo justifica: mientras se espera al proveedor no hay ninguna conexión tomada. */
@IntegrationTest
class GatewayTransaccionIT {

	private final AiGateway gateway;
	private final Puerta puerta;
	private final PlatformTransactionManager transactions;
	private final DataSource dataSource;

	@Autowired
	GatewayTransaccionIT(AiGateway gateway, OrgSettings settings, QuotaCounters counters, UsageRecords usage,
			PlatformTransactionManager transactions, DataSource dataSource) {
		this.gateway = gateway;
		this.puerta = new Puerta(settings, counters, usage, transactions);
		this.transactions = transactions;
		this.dataSource = dataSource;
	}

	@Test
	void con_una_transaccion_o_un_alcance_sin_ella_se_rechaza() {
		TransactionTemplate open = new TransactionTemplate(transactions);
		TransactionTemplate supports = new TransactionTemplate(transactions);
		supports.setPropagationBehavior(TransactionDefinition.PROPAGATION_SUPPORTS);

		for (TransactionTemplate template : List.of(open, supports)) {
			assertThatThrownBy(() -> TenantScope.call(UUID.randomUUID(), () -> template.execute(
					status -> gateway.complete(new AiActor(UUID.randomUUID()), pregunta("hola")))))
					.isInstanceOf(IllegalTransactionStateException.class);
		}
	}

	@Test
	void durante_la_llamada_no_hay_transaccion_ni_conexion_tomada() {
		List<Boolean> seen = new ArrayList<>();
		HikariDataSource pool = (HikariDataSource) dataSource;
		Gateway own = puerta.con(new ScriptedModelProvider() {
			@Override
			public ModelAnswer complete(ModelPrompt prompt, Duration timeout) {
				seen.add(TransactionSynchronizationManager.isSynchronizationActive());
				seen.add(TransactionSynchronizationManager.getResourceMap().isEmpty());
				// Una tarea de fondo puede tener una por un momento; la de este pedido no se soltaría nunca.
				long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
				while (pool.getHikariPoolMXBean().getActiveConnections() > 0 && System.nanoTime() < deadline) {
					Thread.onSpinWait();
				}
				seen.add(pool.getHikariPoolMXBean().getActiveConnections() == 0);
				return ScriptedModelProvider.DEFAULT;
			}
		}, new Puerta.Reloj("2026-12-22T10:00:00Z"));

		pedir(own, puerta.organizacion(), UUID.randomUUID());

		assertThat(seen).containsExactly(false, true, true);
	}
}
