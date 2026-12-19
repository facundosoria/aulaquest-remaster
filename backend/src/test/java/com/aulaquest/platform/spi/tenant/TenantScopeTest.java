package com.aulaquest.platform.spi.tenant;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantScopeTest {

	private static final UUID A = UUID.randomUUID();
	private static final UUID B = UUID.randomUUID();

	@Test
	void la_organizacion_vale_solo_mientras_dura_el_trabajo() {
		assertThat(TenantScope.current()).isEmpty();

		assertThat(TenantScope.call(A, TenantScope::current)).contains(A);

		assertThat(TenantScope.current()).isEmpty();
	}

	@Test
	void al_salir_de_un_trabajo_anidado_vuelve_la_organizacion_de_afuera_aunque_falle() {
		TenantScope.run(A, () -> {
			assertThatThrownBy(() -> TenantScope.run(B, () -> {
				throw new IllegalArgumentException("falla adentro");
			})).isInstanceOf(IllegalArgumentException.class);

			assertThat(TenantScope.current()).contains(A);
		});
	}

	/** Hibernate lee la organización al abrir la transacción: cambiarla después no cambiaría lo que se ve. */
	@Test
	void cambiar_de_organizacion_con_una_transaccion_abierta_se_rechaza() {
		TransactionSynchronizationManager.setActualTransactionActive(true);
		try {
			assertThatThrownBy(() -> TenantScope.run(A, () -> { })).isInstanceOf(IllegalStateException.class);
		} finally {
			TransactionSynchronizationManager.setActualTransactionActive(false);
		}
	}
}
