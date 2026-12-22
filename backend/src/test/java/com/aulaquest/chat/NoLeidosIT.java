package com.aulaquest.chat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.chat.Chat.Curso;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.chat.Chat.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterio 10 (la parte de la sala de la cohorte; la de los directos está en {@code DirectosIT}): los no leídos de cada
 * sala y en total, la marca que no retrocede y lo que no cuenta (lo propio, lo oculto).
 */
@IntegrationTest
class NoLeidosIT {

	private final TestOrganizations organizations;
	private final Chat chat;
	private final JdbcTemplate jdbc;

	@Autowired
	NoLeidosIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.chat = new Chat(accounts, http);
		this.jdbc = jdbc;
	}

	@Test
	void tres_mensajes_ajenos_son_tres_y_marcar_leido_los_baja_y_un_numero_menor_no_los_sube() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.docente(), curso.cohorte().id());
		RestTestClient alumno = curso.alumno();
		mandar(curso.docente(), sala, "uno");
		mandar(curso.docente(), sala, "dos");
		mandar(curso.docente(), sala, "tres");
		mandar(alumno, sala, "lo mío no cuenta");

		Map<String, Object> pendiente = body(noLeidos(alumno).expectStatus().isOk());
		assertThat(pendiente).containsEntry("total", 3);
		assertThat(rooms(pendiente)).containsExactly(Map.of("roomId", sala.toString(), "unread", 3));
		assertThat(body(salaPorId(alumno, sala).expectStatus().isOk())).containsEntry("unread", 3)
				.containsEntry("lastReadSeq", 0).containsEntry("lastSeq", 4);

		assertThat(body(leido(alumno, sala, 2).expectStatus().isOk())).containsEntry("unread", 1);
		assertThat(total(alumno)).isEqualTo(1);
		assertThat(body(leido(alumno, sala, 4).expectStatus().isOk())).containsEntry("unread", 0);
		assertThat(total(alumno)).isZero();
		assertThat(rooms(body(noLeidos(alumno).expectStatus().isOk()))).as("solo las que tienen").isEmpty();

		assertThat(body(leido(alumno, sala, 1).expectStatus().isOk())).as("un número menor no la baja").containsEntry("unread", 0);
		assertThat(body(salaPorId(alumno, sala).expectStatus().isOk())).containsEntry("lastReadSeq", 4);
		mandar(curso.docente(), sala, "cuatro");
		assertThat(total(alumno)).isEqualTo(1);
	}

	@Test
	void cada_uno_lleva_su_cuenta_y_el_total_suma_las_salas() {
		Curso curso = Chat.curso(organizations.create());
		RestTestClient otraCohorteDocente = curso.docente();
		Cohorte segunda = cohorteActiva(otraCohorteDocente);
		UUID inscripcion2 = validado(otraCohorteDocente, curso.alumno(), segunda, "L-2" + UUID.randomUUID().toString().substring(0, 4));
		UUID sala1 = salaId(curso.docente(), curso.cohorte().id());
		UUID sala2 = salaId(curso.docente(), segunda.id());
		mandar(curso.docente(), sala1, "a");
		mandar(curso.docente(), sala1, "b");
		mandar(curso.docente(), sala2, "c");
		mandar(curso.alumno(), sala2, "mío");

		Map<String, Object> pendiente = body(noLeidos(curso.alumno()).expectStatus().isOk());

		assertThat(pendiente).containsEntry("total", 3);
		assertThat(rooms(pendiente)).containsExactlyInAnyOrder(Map.of("roomId", sala1.toString(), "unread", 2),
				Map.of("roomId", sala2.toString(), "unread", 1));
		assertThat(total(curso.docente())).as("el docente tiene lo del alumno: 1").isEqualTo(1);
		assertThat(inscripcion2).isNotNull();
	}

	@Test
	void marcar_mas_alla_del_ultimo_mensaje_o_un_valor_invalido_es_400() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		mandar(curso.docente(), sala, "uno");

		problema(leido(curso.alumno(), sala, 2), 400, "validation-error");
		problema(leido(curso.alumno(), sala, -1), 400, "validation-error");
		problema(leido(curso.alumno(), sala, null), 400, "validation-error");
		problema(leido(curso.alumno(), sala, "uno"), 400, "validation-error");
		problema(leido(curso.alumno(), sala, 1.5), 400, "validation-error");
		assertThat(body(leido(curso.alumno(), sala, 1).expectStatus().isOk())).containsEntry("unread", 0);
		assertThat(body(salaPorId(curso.alumno(), sala).expectStatus().isOk())).containsEntry("lastReadSeq", 1);
	}

	@Test
	void lo_oculto_no_cuenta_como_no_leido() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		mandar(curso.docente(), sala, "uno");
		mandar(curso.docente(), sala, "dos");
		jdbc.update("UPDATE chat_message SET hidden = true WHERE room_id = ? AND seq = 2", sala);

		assertThat(total(curso.alumno())).isEqualTo(1);
		assertThat(body(salaPorId(curso.alumno(), sala).expectStatus().isOk())).containsEntry("unread", 1);
	}

	@Test
	void el_que_ya_no_cursa_no_cuenta_lo_de_esa_sala() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		mandar(curso.docente(), sala, "uno");
		assertThat(total(curso.alumno())).isEqualTo(1);

		Chat.retirar(curso.docente(), curso.inscripcion());

		assertThat(total(curso.alumno())).isZero();
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> rooms(Map<String, Object> pendiente) {
		return (List<Map<String, Object>>) pendiente.get("rooms");
	}
}
