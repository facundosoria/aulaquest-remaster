package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.chat.domain.port.UnreadableMessages.Reason;

import static org.assertj.core.api.Assertions.assertThat;

/** Un motivo guardado sin cifrar, donde eso no se admite, no se muestra. */
class ModerationOpeningTest {

	private static final class SinClaro implements MessageSeal {
		@Override
		public String seal(String text, String context) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Optional<String> open(String sealed, String context) {
			return Optional.empty();
		}

		@Override
		public Optional<String> missingKey(String sealed) {
			return Optional.empty();
		}

		@Override
		public boolean readsPlaintext() {
			return false;
		}
	}

	@Test
	void fuera_de_desarrollo_un_motivo_en_claro_no_se_muestra_y_se_avisa() throws Exception {
		List<Reason> avisos = new ArrayList<>();
		ModerationAction accion = new ModerationAction(UUID.randomUUID(), UUID.randomUUID(), null, ModerationKind.HIDE,
				null, UUID.randomUUID(), Instant.parse("2026-12-24T12:00:00Z"));
		var columna = ModerationAction.class.getDeclaredField("plainReason");
		columna.setAccessible(true);
		columna.set(accion, "de antes");

		new ActionOpening(new SinClaro(), (id, motivo, clave) -> avisos.add(motivo)).open(accion);

		assertThat(accion.reason()).isEqualTo(Message.UNAVAILABLE);
		assertThat(avisos).containsExactly(Reason.PLAINTEXT);
	}
}
