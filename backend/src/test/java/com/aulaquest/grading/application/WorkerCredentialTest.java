package com.aulaquest.grading.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/**
 * La credencial del worker: una configurada que no sirve frena el arranque (Spring arma {@link WorkerSettings} al
 * arrancar y el constructor lanza); sin configurar, no se reconoce nada (criterio 7).
 */
class WorkerCredentialTest {

	private static final String TREINTA_Y_DOS = "abcdefghijklmnopqrstuvwxyz012345";

	@Test
	void una_credencial_corta_o_con_otros_caracteres_frena_el_arranque() {
		for (String mala : new String[] {TREINTA_Y_DOS.substring(1), TREINTA_Y_DOS.substring(1) + " ",
				TREINTA_Y_DOS + " ", TREINTA_Y_DOS.replace('a', 'ñ'), TREINTA_Y_DOS.replace('a', ':'),
				"=".repeat(40), TREINTA_Y_DOS + "=a", "a".repeat(WorkerSettings.MAX_TOKEN + 1)}) {
			assertThatThrownBy(() -> new WorkerSettings(mala)).as(mala).isInstanceOf(IllegalArgumentException.class)
					.hasMessageNotContaining(mala);
		}
	}

	@Test
	void en_los_bordes_arranca() {
		for (String buena : new String[] {TREINTA_Y_DOS, "a".repeat(WorkerSettings.MAX_TOKEN), "A-._~+/" + TREINTA_Y_DOS,
				TREINTA_Y_DOS + "=="}) {
			assertThat(new WorkerSettings(buena).workerToken()).isEqualTo(buena);
		}
		assertThat(new WorkerSettings(TREINTA_Y_DOS).toString()).doesNotContain(TREINTA_Y_DOS);
	}

	@Test
	void sin_configurar_no_reconoce_nada() {
		for (WorkerSettings sinValor : new WorkerSettings[] {new WorkerSettings(null), new WorkerSettings("")}) {
			WorkerCredential credencial = new WorkerCredential(sinValor);
			assertThat(credencial.accepts(null)).isFalse();
			assertThat(credencial.accepts("Bearer ")).isFalse();
			assertThat(credencial.accepts("Bearer null")).isFalse();
		}
	}

	@Test
	void reconoce_solo_la_configurada_detras_de_bearer() {
		WorkerCredential credencial = new WorkerCredential(new WorkerSettings(TREINTA_Y_DOS));

		assertThat(credencial.accepts("Bearer " + TREINTA_Y_DOS)).isTrue();
		for (String mala : new String[] {null, "", TREINTA_Y_DOS, "bearer " + TREINTA_Y_DOS, "Bearer  " + TREINTA_Y_DOS,
				"Bearer " + TREINTA_Y_DOS + "x", "Bearer " + TREINTA_Y_DOS.substring(1), "Basic " + TREINTA_Y_DOS}) {
			assertThat(credencial.accepts(mala)).as(String.valueOf(mala)).isFalse();
		}
	}

	/** La versión mínima del contrato: sin configurar es 1; una que frenaría a todos los workers no arranca. */
	@Test
	void la_version_minima_del_worker_sale_de_la_configuracion_y_va_de_1_a_2() {
		assertThat(new WorkerSettings(TREINTA_Y_DOS).minWorkerContract()).isEqualTo(1);
		var propiedades = new MapConfigurationPropertySource(Map.of("aulaquest.grading.min-worker-contract", "2"));
		assertThat(new Binder(propiedades).bind("aulaquest.grading", WorkerSettings.class).get().minWorkerContract())
				.isEqualTo(2);
		for (int mala : new int[] {0, 3, -1}) {
			assertThatThrownBy(() -> new WorkerSettings(null, mala)).isInstanceOf(IllegalArgumentException.class)
					.hasMessageContaining("min-worker-contract");
		}
	}
}
