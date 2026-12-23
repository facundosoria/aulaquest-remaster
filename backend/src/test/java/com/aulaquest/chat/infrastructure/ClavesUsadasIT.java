package com.aulaquest.chat.infrastructure;

import java.time.Clock;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;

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

	@Autowired
	ClavesUsadasIT(ChatKeyCheck revision, AesGcmMessageSeal sello, JdbcTemplate jdbc) {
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
