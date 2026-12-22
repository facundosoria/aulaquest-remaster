package com.aulaquest.chat.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Lo que saben hacer solos el mensaje, la marca de lectura, el bloqueo, el reporte y el registro de moderación. */
class MensajeYReporteTest {

	private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

	private static Message mensaje(String texto) {
		return new Message(UUID.randomUUID(), 1, UUID.randomUUID(), texto, null, NOW);
	}

	private static void assertProblem(Runnable accion, ProblemType tipo) {
		assertThatThrownBy(accion::run).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(tipo));
	}

	// --- el mensaje -------------------------------------------------------------------------------------------------

	@Test
	void un_mensaje_nace_visible_y_se_oculta_y_restaura() {
		Message mensaje = mensaje("hola");

		assertThat(mensaje.hidden()).isFalse();
		assertThat(mensaje.hide()).isTrue();
		assertThat(mensaje.hide()).as("ocultar uno oculto no cambia nada").isFalse();
		assertThat(mensaje.hidden()).isTrue();
		assertThat(mensaje.restore()).isTrue();
		assertThat(mensaje.restore()).isFalse();
		assertThat(mensaje.hidden()).isFalse();
	}

	@Test
	void el_largo_se_cuenta_en_caracteres_y_llega_a_2000() {
		assertThat(mensaje("😀".repeat(2_000)).body()).hasSize(4_000);
		assertThatThrownBy(() -> mensaje("a".repeat(2_001))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> mensaje("")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void el_numero_de_un_mensaje_empieza_en_1() {
		assertThatThrownBy(() -> new Message(UUID.randomUUID(), 0, UUID.randomUUID(), "a", null, NOW))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void sabe_si_es_de_una_cuenta() {
		UUID autor = UUID.randomUUID();
		Message mensaje = new Message(UUID.randomUUID(), 1, autor, "a", null, NOW);

		assertThat(mensaje.isBy(autor)).isTrue();
		assertThat(mensaje.isBy(UUID.randomUUID())).isFalse();
	}

	// --- lo leído -----------------------------------------------------------------------------------------------------

	@Test
	void la_marca_de_lectura_sube_y_no_retrocede() {
		ReadState marca = new ReadState(UUID.randomUUID(), UUID.randomUUID(), 5, NOW);

		assertThat(marca.advanceTo(9, NOW.plusSeconds(1))).isTrue();
		assertThat(marca.lastReadSeq()).isEqualTo(9);
		assertThat(marca.updatedAt()).isEqualTo(NOW.plusSeconds(1));
		assertThat(marca.advanceTo(3, NOW.plusSeconds(2))).as("un número menor no la baja").isFalse();
		assertThat(marca.advanceTo(9, NOW.plusSeconds(2))).as("el mismo número no cambia nada").isFalse();
		assertThat(marca.lastReadSeq()).isEqualTo(9);
		assertThat(marca.updatedAt()).isEqualTo(NOW.plusSeconds(1));
	}

	@Test
	void la_marca_no_es_negativa() {
		assertThatThrownBy(() -> new ReadState(UUID.randomUUID(), UUID.randomUUID(), -1, NOW))
				.isInstanceOf(IllegalArgumentException.class);
	}

	// --- el bloqueo ----------------------------------------------------------------------------------------------------

	@Test
	void nadie_se_bloquea_a_si_mismo() {
		UUID cuenta = UUID.randomUUID();

		assertThatThrownBy(() -> new Block(cuenta, cuenta, NOW)).isInstanceOf(IllegalArgumentException.class);
		assertThat(new Block(cuenta, UUID.randomUUID(), NOW).blockerId()).isEqualTo(cuenta);
	}

	// --- el reporte ---------------------------------------------------------------------------------------------------

	private static Report reporte(ReportReason motivo, String comentario) {
		return new Report(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), motivo,
				comentario, NOW);
	}

	@Test
	void el_motivo_otro_pide_comentario() {
		assertProblem(() -> reporte(ReportReason.OTHER, null), ProblemType.VALIDATION_ERROR);
		assertProblem(() -> reporte(ReportReason.OTHER, "  "), ProblemType.VALIDATION_ERROR);
		assertThat(reporte(ReportReason.OTHER, "no corresponde").comment()).isEqualTo("no corresponde");
		assertThat(reporte(ReportReason.SPAM, null).comment()).isNull();
	}

	@Test
	void un_reporte_nace_pendiente_y_se_resuelve_una_vez() {
		Report reporte = reporte(ReportReason.SPAM, null);
		UUID moderador = UUID.randomUUID();

		assertThat(reporte.isPending()).isTrue();
		reporte.close(ReportStatus.RESOLVED, "se ocultó", moderador, NOW.plusSeconds(5));

		assertThat(reporte.status()).isEqualTo(ReportStatus.RESOLVED);
		assertThat(reporte.resolutionNotes()).isEqualTo("se ocultó");
		assertThat(reporte.resolvedBy()).isEqualTo(moderador);
		assertThat(reporte.resolvedAt()).isEqualTo(NOW.plusSeconds(5));
		assertProblem(() -> reporte.close(ReportStatus.DISMISSED, "otra vez", moderador, NOW), ProblemType.CONFLICT);
		assertThat(reporte.status()).isEqualTo(ReportStatus.RESOLVED);
	}

	@Test
	void un_reporte_no_se_cierra_como_pendiente() {
		assertThatThrownBy(() -> reporte(ReportReason.SPAM, null).close(ReportStatus.PENDING, "x", UUID.randomUUID(), NOW))
				.isInstanceOf(IllegalArgumentException.class);
	}

	// --- el registro --------------------------------------------------------------------------------------------------

	@Test
	void resolver_y_descartar_llevan_el_reporte_y_ocultar_y_restaurar_no() {
		UUID sala = UUID.randomUUID();
		UUID mensaje = UUID.randomUUID();
		UUID reporte = UUID.randomUUID();
		UUID actor = UUID.randomUUID();

		new ModerationAction(sala, mensaje, null, ModerationKind.HIDE, "spam", actor, NOW);
		new ModerationAction(sala, mensaje, null, ModerationKind.RESTORE, null, actor, NOW);
		new ModerationAction(sala, mensaje, reporte, ModerationKind.RESOLVE_REPORT, "ok", actor, NOW);
		new ModerationAction(sala, mensaje, reporte, ModerationKind.DISMISS_REPORT, "no es", actor, NOW);

		assertThatThrownBy(() -> new ModerationAction(sala, mensaje, reporte, ModerationKind.HIDE, "x", actor, NOW))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ModerationAction(sala, mensaje, null, ModerationKind.RESOLVE_REPORT, "x", actor, NOW))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
