package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.chat.domain.port.UnreadableMessages.Reason;
import com.aulaquest.platform.spi.tenant.TenantScope;

import static org.assertj.core.api.Assertions.assertThat;

/** A qué se ata cada texto de la moderación, y qué pasa con uno guardado sin cifrar. */
class ModerationSealingTest {

	private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");

	/** Un sello de mentira que anota con qué contexto se cerró cada valor. */
	private static final class Sello implements MessageSeal {
		private final List<String> contextos = new ArrayList<>();
		private final boolean claro;

		private Sello(boolean claro) {
			this.claro = claro;
		}

		@Override
		public String seal(String text, String context) {
			contextos.add(context);
			return "sellado";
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
			return claro;
		}
	}

	private static Report reporte(String comentario) {
		return new Report(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), ReportReason.SPAM,
				comentario, NOW);
	}

	@Test
	void cada_valor_lleva_su_organizacion_su_columna_su_fila_su_mensaje_y_quien_lo_hizo() {
		UUID organizacion = UUID.randomUUID();
		Sello sello = new Sello(false);
		Report reporte = reporte("un comentario");
		ModerationAction accion = new ModerationAction(UUID.randomUUID(), UUID.randomUUID(), null, ModerationKind.HIDE,
				"motivo", UUID.randomUUID(), NOW);

		TenantScope.run(organizacion, () -> {
			new ReportSealing(sello, (id, columna, motivo, clave) -> { }).seal(reporte);
			new ActionSealing(sello).seal(accion);
		});

		assertThat(sello.contextos).containsExactly(
				"chat_report.comment|" + organizacion + "|" + reporte.getId() + "|" + reporte.messageId() + "|"
						+ reporte.reporterId(),
				"chat_moderation_action.reason|" + organizacion + "|" + accion.getId() + "|" + accion.messageId() + "|"
						+ accion.actorId() + "|HIDE");
	}

	@Test
	void las_notas_llevan_ademas_quien_resolvio() throws Exception {
		UUID organizacion = UUID.randomUUID();
		UUID moderador = UUID.randomUUID();
		Sello sello = new Sello(false);
		Report reporte = reporte(null);
		var campo = Report.class.getDeclaredField("organizationId");
		campo.setAccessible(true);
		campo.set(reporte, organizacion);
		reporte.close(ReportStatus.RESOLVED, "unas notas", moderador, NOW);

		new ReportSealing(sello, (id, columna, motivo, clave) -> { }).sealNotes(reporte);

		assertThat(sello.contextos).containsExactly("chat_report.resolution_notes|" + organizacion + "|" + reporte.getId()
				+ "|" + reporte.messageId() + "|" + reporte.reporterId() + "|" + moderador);
	}

	@Test
	void sin_comentario_no_se_cifra_nada() {
		Sello sello = new Sello(false);

		TenantScope.run(UUID.randomUUID(), () -> new ReportSealing(sello, (id, columna, motivo, clave) -> { })
				.seal(reporte(null)));

		assertThat(sello.contextos).isEmpty();
	}

	@Test
	void un_texto_en_claro_solo_se_da_por_bueno_si_el_sello_lo_admite() throws Exception {
		List<Reason> avisos = new ArrayList<>();

		Report enDesarrollo = cargadoEnClaro(new Sello(true), avisos);
		assertThat(enDesarrollo.comment()).isEqualTo("de antes");
		assertThat(enDesarrollo.resolutionNotes()).isNull();
		assertThat(avisos).isEmpty();

		assertThat(cargadoEnClaro(new Sello(false), avisos).comment()).isEqualTo(Message.UNAVAILABLE);
		assertThat(avisos).containsExactly(Reason.PLAINTEXT);
	}

	/** Como lo deja Hibernate al cargar una fila de antes: solo la columna en claro. */
	private static Report cargadoEnClaro(MessageSeal sello, List<Reason> avisos) throws Exception {
		Report reporte = reporte(null);
		var columna = Report.class.getDeclaredField("plainComment");
		columna.setAccessible(true);
		columna.set(reporte, "de antes");
		new ReportSealing(sello, (id, c, motivo, clave) -> avisos.add(motivo)).open(reporte);
		return reporte;
	}
}
