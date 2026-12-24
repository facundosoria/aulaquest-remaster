package com.aulaquest.chat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;

import static com.aulaquest.chat.Chat.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El comentario del reporte, las notas de la resolución y el motivo de moderación, en la base. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class CifradoModeracionIT {

	private static final String NO_DISPONIBLE = "[mensaje no disponible]";

	private final TestOrganizations organizations;
	private final Chat chat;
	private final JdbcTemplate jdbc;
	private final MessageSeal sello;

	@Autowired
	CifradoModeracionIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			JdbcTemplate jdbc, MessageSeal sello) {
		this.organizations = organizations;
		this.chat = new Chat(accounts, http);
		this.jdbc = jdbc;
		this.sello = sello;
	}

	/** Una cohorte con dos mensajes del alumno, cada uno reportado por otro. */
	private record Caso(Curso curso, UUID mensaje, UUID otroMensaje, UUID reporte, UUID otroReporte) {
	}

	private Caso caso(String comentario) {
		Curso curso = Chat.curso(organizations.create());
		var beta = chat.alumno(curso, "Beta");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID uno = mandarId(curso.alumno(), sala, "uno");
		UUID dos = mandarId(curso.alumno(), sala, "dos");
		return new Caso(curso, uno, dos,
				id(reportar(beta.client(), uno, "OTHER", comentario).expectStatus().isCreated()),
				id(reportar(beta.client(), dos, "OTHER", "el otro comentario").expectStatus().isCreated()));
	}

	private Map<String, Object> fila(UUID reporte) {
		return jdbc.queryForMap("SELECT organization_id, comment, comment_sealed, resolution_notes,"
				+ " resolution_notes_sealed FROM chat_report WHERE id = ?", reporte);
	}

	private Map<String, Object> accion(UUID mensaje, String tipo) {
		return jdbc.queryForMap("SELECT id, organization_id, message_id, actor_id, action, reason, reason_sealed"
				+ " FROM chat_moderation_action WHERE message_id = ? AND action = ?", mensaje, tipo);
	}

	private static String contexto(Map<String, Object> accion) {
		return "chat_moderation_action.reason|" + accion.get("organization_id") + "|" + accion.get("id") + "|"
				+ accion.get("message_id") + "|" + accion.get("actor_id") + "|" + accion.get("action");
	}

	private Map<String, Object> listado(Caso caso, String estado, UUID reporte) {
		return items(reportes(caso.curso().docente(), caso.curso().cohorte().id(), "status=" + estado)
				.expectStatus().isOk()).stream().filter(r -> r.get("id").equals(reporte.toString())).findFirst()
				.orElseThrow();
	}

	@Test
	void ninguno_queda_en_claro_la_api_no_cambia_y_las_notas_se_cifran_en_sus_dos_copias() {
		Caso caso = caso("me trató muy mal");
		ocultar(caso.curso().docente(), caso.mensaje(), "insulta a Beta").expectStatus().isOk();
		assertThat(Chat.body(resolver(caso.curso().docente(), caso.reporte(), "RESOLVED", "hablé con él")
				.expectStatus().isOk())).containsEntry("resolutionNotes", "hablé con él")
				.containsEntry("comment", "me trató muy mal");

		Map<String, Object> reporte = fila(caso.reporte());
		assertThat(reporte).containsEntry("comment", null).containsEntry("resolution_notes", null);
		assertThat((String) reporte.get("comment_sealed")).startsWith("v1:test:").doesNotContain("mal");
		assertThat((String) reporte.get("resolution_notes_sealed")).startsWith("v1:test:").doesNotContain("habl");
		assertThat(listado(caso, "RESOLVED", caso.reporte())).containsEntry("resolutionNotes", "hablé con él")
				.containsEntry("comment", "me trató muy mal");

		Map<String, Object> oculta = accion(caso.mensaje(), "HIDE");
		Map<String, Object> resuelta = accion(caso.mensaje(), "RESOLVE_REPORT");
		assertThat(oculta).containsEntry("reason", null);
		assertThat(resuelta).containsEntry("reason", null);
		assertThat(sello.open((String) oculta.get("reason_sealed"), contexto(oculta))).contains("insulta a Beta");
		assertThat(sello.open((String) resuelta.get("reason_sealed"), contexto(resuelta))).contains("hablé con él");
		// La copia de la acción no abre en otra fila, ni con otra organización.
		assertThat(sello.open((String) resuelta.get("reason_sealed"), contexto(oculta))).isEmpty();
		assertThat(sello.open((String) oculta.get("reason_sealed"),
				contexto(oculta).replace(oculta.get("organization_id").toString(), UUID.randomUUID().toString()))).isEmpty();
	}

	@Test
	void un_valor_copiado_a_otra_fila_o_a_otra_columna_no_se_lee() {
		Caso caso = caso("el primero");
		resolver(caso.curso().docente(), caso.reporte(), "RESOLVED", "las notas").expectStatus().isOk();
		resolver(caso.curso().docente(), caso.otroReporte(), "DISMISSED", "otras notas").expectStatus().isOk();
		Map<String, Object> origen = fila(caso.reporte());

		// Fila: el comentario y las notas de uno, en el otro.
		jdbc.update("UPDATE chat_report SET comment_sealed = ?, resolution_notes_sealed = ? WHERE id = ?",
				origen.get("comment_sealed"), origen.get("resolution_notes_sealed"), caso.otroReporte());
		assertThat(listado(caso, "DISMISSED", caso.otroReporte())).containsEntry("comment", NO_DISPONIBLE)
				.containsEntry("resolutionNotes", NO_DISPONIBLE);
		// Columna: cruzados dentro de la misma fila.
		jdbc.update("UPDATE chat_report SET comment_sealed = resolution_notes_sealed,"
				+ " resolution_notes_sealed = comment_sealed WHERE id = ?", caso.reporte());
		assertThat(listado(caso, "RESOLVED", caso.reporte())).containsEntry("comment", NO_DISPONIBLE)
				.containsEntry("resolutionNotes", NO_DISPONIBLE);
		// Mensaje: la fila entera pasada a otro mensaje.
		jdbc.update("UPDATE chat_report SET comment_sealed = ?, resolution_notes_sealed = ?, message_id = ? WHERE id = ?",
				origen.get("comment_sealed"), origen.get("resolution_notes_sealed"), caso.otroMensaje(), caso.reporte());
		assertThat(listado(caso, "RESOLVED", caso.reporte())).containsEntry("comment", NO_DISPONIBLE);
	}

	@Test
	void cambiar_quien_reporto_quien_modero_o_que_hizo_deja_el_texto_sin_abrir() {
		Caso caso = caso("lo que conté");
		ocultar(caso.curso().docente(), caso.mensaje(), "el motivo").expectStatus().isOk();
		resolver(caso.curso().docente(), caso.reporte(), "RESOLVED", "las notas").expectStatus().isOk();

		// Las notas no pueden quedar a nombre de otro moderador; el comentario no depende de quién resolvió.
		Object moderador = jdbc.queryForObject("SELECT resolved_by FROM chat_report WHERE id = ?", UUID.class,
				caso.reporte());
		jdbc.update("UPDATE chat_report SET resolved_by = reporter_id WHERE id = ?", caso.reporte());
		assertThat(listado(caso, "RESOLVED", caso.reporte())).containsEntry("resolutionNotes", NO_DISPONIBLE)
				.containsEntry("comment", "lo que conté");
		jdbc.update("UPDATE chat_report SET resolved_by = ? WHERE id = ?", moderador, caso.reporte());
		// El comentario no puede quedar a nombre de otra cuenta.
		jdbc.update("UPDATE chat_report SET reporter_id = resolved_by WHERE id = ?", caso.reporte());
		assertThat(listado(caso, "RESOLVED", caso.reporte())).containsEntry("comment", NO_DISPONIBLE);

		String sellado = (String) accion(caso.mensaje(), "HIDE").get("reason_sealed");
		assertThat(sello.open(sellado, contexto(accion(caso.mensaje(), "HIDE")))).contains("el motivo");
		jdbc.update("UPDATE chat_moderation_action SET actor_id = ? WHERE message_id = ? AND action = 'HIDE'",
				UUID.randomUUID(), caso.mensaje());
		assertThat(sello.open(sellado, contexto(accion(caso.mensaje(), "HIDE")))).isEmpty();
		jdbc.update("UPDATE chat_moderation_action SET action = 'DISMISS_REPORT' WHERE message_id = ? AND action = 'RESOLVE_REPORT'",
				caso.mensaje());
		Map<String, Object> cambiada = accion(caso.mensaje(), "DISMISS_REPORT");
		assertThat(sello.open((String) cambiada.get("reason_sealed"), contexto(cambiada))).isEmpty();
	}

	@Test
	void un_reporte_ilegible_no_rompe_la_lista_se_resuelve_igual_y_deja_una_linea(CapturedOutput salida) {
		Caso caso = caso("texto reservado");
		String roto = ((String) fila(caso.reporte()).get("comment_sealed")).replaceFirst("v1:test:", "v1:retirada-8:");
		jdbc.update("UPDATE chat_report SET comment_sealed = ? WHERE id = ?", roto, caso.reporte());

		assertThat(listado(caso, "PENDING", caso.reporte())).containsEntry("comment", NO_DISPONIBLE);
		assertThat(salida.getAll().lines().filter(linea -> linea.contains(caso.reporte().toString()))).singleElement()
				.asString().contains("1 textos", "[retirada-8]", "comment del reporte").doesNotContain("reservado", "v1:");

		assertThat(Chat.body(resolver(caso.curso().docente(), caso.reporte(), "RESOLVED", "visto").expectStatus().isOk()))
				.containsEntry("status", "RESOLVED").containsEntry("comment", NO_DISPONIBLE)
				.containsEntry("resolutionNotes", "visto");
		assertThat(fila(caso.reporte())).containsEntry("comment_sealed", roto);
	}

	@Test
	void los_textos_mas_largos_entran_cifrados_y_las_columnas_miden_lo_del_id_mas_largo() {
		String largo = "😀".repeat(500);
		Caso caso = caso(largo);
		ocultar(caso.curso().docente(), caso.mensaje(), largo).expectStatus().isOk();
		resolver(caso.curso().docente(), caso.reporte(), "RESOLVED", largo).expectStatus().isOk();

		assertThat(listado(caso, "RESOLVED", caso.reporte())).containsEntry("comment", largo)
				.containsEntry("resolutionNotes", largo);
		// Con el id "test" (4) miden 2.712; con uno de 32, 28 más: lo que declara cada columna.
		assertThat((String) accion(caso.mensaje(), "HIDE").get("reason_sealed")).hasSize(2_712);
		assertThat(jdbc.queryForList("SELECT character_maximum_length FROM information_schema.columns WHERE column_name IN"
				+ " ('comment_sealed', 'resolution_notes_sealed', 'reason_sealed')", Integer.class))
				.containsExactly(2_740, 2_740, 2_740);
	}

	@Test
	void lo_guardado_antes_en_claro_se_sigue_leyendo_y_no_conviven_las_dos_columnas() {
		Caso caso = caso("de ahora");
		jdbc.update("UPDATE chat_report SET comment = 'de antes', comment_sealed = NULL WHERE id = ?", caso.reporte());

		assertThat(listado(caso, "PENDING", caso.reporte())).containsEntry("comment", "de antes");
		assertThatThrownBy(() -> jdbc.update("UPDATE chat_report SET comment = 'x' WHERE id = ?", caso.otroReporte()))
				.isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("chat_report_comment_check");
		ocultar(caso.curso().docente(), caso.mensaje(), "motivo").expectStatus().isOk();
		assertThatThrownBy(() -> jdbc.update("UPDATE chat_moderation_action SET reason = 'x' WHERE message_id = ?",
				caso.mensaje())).isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("chat_moderation_reason_check");
	}
}
