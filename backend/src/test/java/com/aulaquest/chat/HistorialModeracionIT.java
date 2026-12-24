package com.aulaquest.chat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import com.aulaquest.chat.Chat.Cuenta;
import com.aulaquest.chat.Chat.Curso;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;

import static com.aulaquest.chat.Chat.*;
import static org.assertj.core.api.Assertions.assertThat;

/** El historial de moderación de la sala de una cohorte: quién lo ve y qué muestra. */
@IntegrationTest
class HistorialModeracionIT {

	private static final String URL = "/api/v1/chat/cohorts/{cohortId}/moderation-actions";

	private final TestOrganizations organizations;
	private final Chat chat;
	private final JdbcTemplate jdbc;

	@Autowired
	HistorialModeracionIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.chat = new Chat(accounts, http);
		this.jdbc = jdbc;
	}

	private static RestTestClient.ResponseSpec historial(RestTestClient client, UUID cohortId, String consulta) {
		return get(client, URL + "?" + consulta, cohortId);
	}

	@Test
	void muestra_cada_accion_con_su_motivo_quien_la_hizo_y_el_mensaje_de_la_mas_nueva_a_la_mas_vieja() {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID cohorte = curso.cohorte().id();
		assertThat(items(historial(curso.docente(), cohorte, "").expectStatus().isOk())).isEmpty();
		UUID mensaje = mandarId(curso.alumno(), salaId(curso.alumno(), cohorte), "algo feo");
		UUID reporte = id(reportar(beta.client(), mensaje, "SPAM", null).expectStatus().isCreated());
		ocultar(curso.docente(), mensaje, "insulta a Beta").expectStatus().isOk();
		restaurar(curso.docente(), mensaje).expectStatus().isOk();
		resolver(curso.docente(), reporte, "DISMISSED", "lo hablamos").expectStatus().isOk();

		List<Map<String, Object>> filas = items(historial(curso.docente(), cohorte, "").expectStatus().isOk());

		assertThat(filas).extracting(f -> f.get("action")).containsExactly("DISMISS_REPORT", "RESTORE", "HIDE");
		assertThat(filas).extracting(f -> f.get("reason")).containsExactly("lo hablamos", null, "insulta a Beta");
		assertThat(filas).extracting(f -> f.get("reportId")).containsExactly(reporte.toString(), null, null);
		assertThat(filas).allSatisfy(fila -> {
			assertThat(fila).containsKeys("id", "createdAt");
			assertThat(fila.get("moderator")).asString().contains("id=").contains("firstNames=");
			assertThat(fila.get("message")).asString().contains(mensaje.toString()).contains("algo feo");
		});
		Map<String, Object> segunda = body(historial(curso.docente(), cohorte, "page=1&size=2").expectStatus().isOk());
		assertThat(segunda).containsEntry("totalItems", 3);
		assertThat((List<?>) segunda.get("items")).hasSize(1);
		problema(historial(curso.docente(), cohorte, "size=101"), 400, "validation-error");
		historial(curso.docente(), cohorte, "size=100").expectStatus().isOk();
	}

	@Test
	void lo_ve_quien_modera_la_cohorte_y_un_alumno_nunca() {
		TestOrganization escuela = organizations.create();
		Curso curso = Chat.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		UUID mensaje = mandarId(curso.alumno(), salaId(curso.alumno(), cohorte), "algo");
		ocultar(curso.docente(), mensaje, "el motivo").expectStatus().isOk();
		Cuenta gestora = chat.docente(curso, "Gestora", "GESTOR");
		Cuenta lectora = chat.docente(curso, "Lectora", "PROFESSOR_READ_ONLY");
		Cuenta ajena = chat.cuenta(escuela, Role.PROFESSOR, "Ajena");

		historial(gestora.client(), cohorte, "").expectStatus().isOk();
		historial(escuela.as(Role.ADMIN), cohorte, "").expectStatus().isOk();
		for (RestTestClient sinPermiso : List.of(curso.alumno(), lectora.client(), ajena.client())) {
			problema(historial(sinPermiso, cohorte, ""), 403, "forbidden");
		}
		problema(historial(organizations.create().as(Role.ADMIN), cohorte, ""), 404, "not-found");
	}

	@Test
	void el_de_otra_cohorte_no_se_mezcla() {
		TestOrganization escuela = organizations.create();
		Curso una = Chat.curso(escuela);
		Curso otra = Chat.curso(escuela);
		ocultar(una.docente(), mandarId(una.alumno(), salaId(una.alumno(), una.cohorte().id()), "a"), "de una")
				.expectStatus().isOk();
		ocultar(otra.docente(), mandarId(otra.alumno(), salaId(otra.alumno(), otra.cohorte().id()), "b"), "de otra")
				.expectStatus().isOk();

		assertThat(items(historial(una.docente(), una.cohorte().id(), "").expectStatus().isOk()))
				.extracting(f -> f.get("reason")).containsExactly("de una");
	}

	@Test
	void un_motivo_ilegible_no_impide_ver_el_resto_y_uno_anterior_en_claro_se_lee_en_test() {
		Curso curso = Chat.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID sala = salaId(curso.alumno(), cohorte);
		UUID uno = mandarId(curso.alumno(), sala, "uno");
		UUID dos = mandarId(curso.alumno(), sala, "dos");
		ocultar(curso.docente(), uno, "primero").expectStatus().isOk();
		ocultar(curso.docente(), dos, "segundo").expectStatus().isOk();
		jdbc.update("UPDATE chat_moderation_action SET reason_sealed = reason_sealed || 'x' WHERE message_id = ?", dos);

		assertThat(items(historial(curso.docente(), cohorte, "").expectStatus().isOk()))
				.extracting(f -> f.get("reason")).containsExactly("[mensaje no disponible]", "primero");

		jdbc.update("UPDATE chat_moderation_action SET reason = 'de antes', reason_sealed = NULL WHERE message_id = ?", uno);
		assertThat(items(historial(curso.docente(), cohorte, "").expectStatus().isOk()))
				.extracting(f -> f.get("reason")).containsExactly("[mensaje no disponible]", "de antes");
	}
}
