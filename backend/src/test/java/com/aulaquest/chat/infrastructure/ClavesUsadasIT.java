package com.aulaquest.chat.infrastructure;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.aulaquest.chat.domain.KeyUse;
import com.aulaquest.chat.domain.port.KeyUses;
import com.aulaquest.testsupport.IntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;

/** El aviso de arranque sobre las claves con las que se escribió. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class ClavesUsadasIT {

	private final ChatKeyCheck revision;
	private final AesGcmMessageSeal sello;
	private final JdbcTemplate jdbc;

	private final KeyUses claves;
	private final PlatformTransactionManager transacciones;

	@Autowired
	ClavesUsadasIT(ChatKeyCheck revision, AesGcmMessageSeal sello, JdbcTemplate jdbc, KeyUses claves,
			PlatformTransactionManager transacciones) {
		this.claves = claves;
		this.transacciones = transacciones;
		this.revision = revision;
		this.sello = sello;
		this.jdbc = jdbc;
	}

	@Test
	void al_arrancar_anota_la_activa_y_avisa_de_una_que_ya_no_esta(CapturedOutput salida) {
		assertThat(jdbc.queryForList("SELECT key_id FROM chat_key_use", String.class)).contains("test");
		jdbc.update("INSERT INTO chat_key_use (key_id, first_used_at) VALUES ('quitada-9', now())");
		try {
			revision.check();
		}
		finally {
			jdbc.update("DELETE FROM chat_key_use WHERE key_id = 'quitada-9'");
		}

		assertThat(salida.getAll().lines().filter(linea -> linea.contains("quitada-9"))).singleElement().asString()
				.contains("WARN", "no están configuradas", "[quitada-9]");
	}

	/**
	 * Dos instancias a la vez: la otra tiene la fila insertada sin confirmar, así que esta no la ve, intenta anotarla,
	 * espera y choca con la clave repetida.
	 */
	@Test
	void si_otra_instancia_la_anota_a_la_vez_no_avisa_de_nada(CapturedOutput salida) throws Exception {
		String id = "cruce-" + UUID.randomUUID().toString().substring(0, 8);
		byte[] bytes = new byte[32];
		new SecureRandom().nextBytes(bytes);
		ChatKeyCheck segunda = new ChatKeyCheck(claves,
				AesGcmMessageSeal.of(id + ":" + Base64.getEncoder().encodeToString(bytes), id, true), Clock.systemUTC());
		Thread hilo = new Thread(segunda::check, "cruce-claves");
		try {
			new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
				jdbc.update("INSERT INTO chat_key_use (key_id, first_used_at) VALUES (?, now())", id);
				hilo.start();
				esperarQueSeTrabe();
			});
			hilo.join(30_000);

			assertThat(hilo.isAlive()).isFalse();
			assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_key_use WHERE key_id = ?", Integer.class, id))
					.isEqualTo(1);
			assertThat(salida.getAll().lines().filter(linea -> linea.contains("cruce-claves]")))
					.noneMatch(linea -> linea.contains("no se pudo revisar"));
		}
		finally {
			jdbc.update("DELETE FROM chat_key_use WHERE key_id = ?", id);
		}
	}

	private void esperarQueSeTrabe() {
		for (int i = 0; i < 1_000; i++) {
			// Dentro de una transacción la vista queda fija desde la primera lectura.
			jdbc.execute("SELECT pg_stat_clear_snapshot()");
			Integer trabados = jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = "
					+ "current_database() AND wait_event_type = 'Lock' AND query ILIKE '%chat_key_use%'", Integer.class);
			if (trabados > 0) {
				return;
			}
			try {
				Thread.sleep(10);
			}
			catch (InterruptedException interrupted) {
				throw new IllegalStateException(interrupted);
			}
		}
		throw new AssertionError("La segunda instancia no llegó a esperar la fila");
	}

	/** El choque es un aviso si después la fila no está: no era otra instancia anotando lo mismo. */
	@Test
	void un_choque_sin_la_fila_anotada_si_avisa(CapturedOutput salida) throws Exception {
		KeyUses rota = new KeyUses() {
			@Override
			public List<KeyUse> findAll() {
				return List.of();
			}

			@Override
			public KeyUse save(KeyUse use) {
				throw new DataIntegrityViolationException("otra restricción de mentira");
			}
		};
		Thread hilo = new Thread(new ChatKeyCheck(rota, sello, Clock.systemUTC())::check, "choque-claves");

		hilo.start();
		hilo.join(30_000);

		assertThat(salida.getAll().lines().filter(linea -> linea.contains("choque-claves]")))
				.anyMatch(linea -> linea.contains("no se pudo revisar"));
	}

	@Test
	void si_no_se_puede_revisar_avisa_y_no_frena_el_arranque(CapturedOutput salida) {
		KeyUses rota = new KeyUses() {
			@Override
			public List<KeyUse> findAll() {
				throw new IllegalStateException("base caída de mentira");
			}

			@Override
			public KeyUse save(KeyUse use) {
				return use;
			}
		};

		new ChatKeyCheck(rota, sello, Clock.systemUTC()).check();

		assertThat(salida.getAll()).contains("no se pudo revisar con qué claves se escribió");
	}
}
