package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.chat.domain.port.UnreadableMessages.Reason;
import com.aulaquest.platform.spi.tenant.TenantScope;

import static org.assertj.core.api.Assertions.assertThat;

/** Lo que hace la entity con un texto guardado sin cifrar, según dónde corre. */
class MessageSealingTest {

	private static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");

	/** Un sello de mentira: acá no se prueba el cifrado ({@code AesGcmMessageSealTest}). */
	private record Sello(boolean readsPlaintext) implements MessageSeal {
		@Override
		public String seal(String text, String context) {
			return context + "#" + text;
		}

		@Override
		public Optional<String> missingKey(String sealed) {
			return Optional.empty();
		}

		@Override
		public Optional<String> open(String sealed, String context) {
			return sealed.startsWith(context + "#") ? Optional.of(sealed.substring(context.length() + 1))
					: Optional.empty();
		}
	}

	@Test
	void un_texto_sin_cifrar_solo_se_da_por_bueno_si_el_sello_lo_admite() throws Exception {
		assertThat(cargadoEnClaro(new Sello(true)).body()).isEqualTo("de antes");
		Message fuera = cargadoEnClaro(new Sello(false));

		assertThat(fuera.body()).isEqualTo(Message.UNAVAILABLE);
		assertThat(fuera.says("de antes")).isFalse();
		assertThat(fuera.says(Message.UNAVAILABLE)).as("el aviso no es su texto").isFalse();
	}

	@Test
	void el_contexto_lleva_la_organizacion_del_hilo() {
		UUID organizacion = UUID.randomUUID();
		Message mensaje = new Message(UUID.randomUUID(), 1, UUID.randomUUID(), "hola", null, NOW);
		StringBuilder guardado = new StringBuilder();
		MessageSeal sello = new MessageSeal() {
			@Override
			public String seal(String text, String context) {
				guardado.append(context);
				return context;
			}

			@Override
			public Optional<String> open(String sealed, String context) {
				return Optional.empty();
			}

			@Override
			public boolean readsPlaintext() {
				return false;
			}

			@Override
			public Optional<String> missingKey(String sealed) {
				return Optional.empty();
			}
		};

		TenantScope.run(organizacion, () -> new MessageSealing(sello, (id, motivo, clave) -> { }).seal(mensaje));

		assertThat(guardado.toString()).isEqualTo("chat_message|" + organizacion + "|" + mensaje.roomId() + "|"
				+ mensaje.id() + "|1|" + mensaje.authorId());
	}

	/** Como lo deja Hibernate al cargar una fila de antes: solo la columna en claro. */
	private static Message cargadoEnClaro(MessageSeal sello) throws Exception {
		Message mensaje = new Message(UUID.randomUUID(), 1, UUID.randomUUID(), "x", null, NOW);
		var columna = Message.class.getDeclaredField("plaintext");
		columna.setAccessible(true);
		columna.set(mensaje, "de antes");
		new MessageSealing(sello, (id, motivo, clave) -> assertThat(motivo).isEqualTo(Reason.PLAINTEXT))
				.open(mensaje);
		return mensaje;
	}
}
