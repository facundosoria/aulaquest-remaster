package com.aulaquest.chat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.chat.Chat.Cuenta;
import com.aulaquest.chat.Chat.Curso;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.chat.Chat.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterio 19: con dos organizaciones, lo de una no existe para la otra. Pedir la sala de una cohorte ajena (por la
 * cohorte o por su id), sus mensajes, un reporte o un directo ajeno, abrir un directo o bloquear a una cuenta de la
 * otra, reportar o moderar un mensaje ajeno: 404, también para el administrador y el docente de la otra, y sin tocar
 * nada del dato. Las listas de cada organización traen solo lo suyo. La barrera en sí (que toda entity sea de una
 * organización) la comprueba {@code DataOwnershipTest}; acá se comprueba de punta a punta.
 */
@IntegrationTest
class AislamientoChatIT {

	private final TestOrganizations organizations;
	private final Chat chat;
	private final JdbcTemplate jdbc;

	@Autowired
	AislamientoChatIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.chat = new Chat(accounts, http);
		this.jdbc = jdbc;
	}

	/** Pedir la sala, los mensajes, escribir o marcar leído en la cohorte o la sala de la otra organización: 404. */
	@Test
	void la_sala_los_mensajes_y_las_marcas_de_otra_organizacion_son_404() {
		Curso uno = Chat.curso(organizations.create());
		Curso dos = Chat.curso(organizations.create());
		UUID sala = salaId(uno.alumno(), uno.cohorte().id());
		mandar(uno.alumno(), sala, "de la organización uno");
		// Una cohorte de la otra organización que todavía no tiene sala: pedirla desde afuera no la crea.
		Cohorte sinSala = Chat.cohorteActiva(uno.docente());

		for (RestTestClient ajeno : List.of(dos.alumno(), dos.docente(), dos.escuela().as(Role.ADMIN),
				dos.escuela().as(Role.GESTOR))) {
			problema(Chat.sala(ajeno, uno.cohorte().id()), 404, "not-found");
			problema(Chat.sala(ajeno, sinSala.id()), 404, "not-found");
			problema(salaPorId(ajeno, sala), 404, "not-found");
			problema(mensajes(ajeno, sala, ""), 404, "not-found");
			problema(enviar(ajeno, sala, "intruso"), 404, "not-found");
			problema(leido(ajeno, sala, 1), 404, "not-found");
		}
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_room WHERE cohort_id = ?", Integer.class, sinSala.id()))
				.as("pedirla desde otra organización no crea la sala").isZero();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message WHERE room_id = ?", Integer.class, sala)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_read_state WHERE room_id = ?", Integer.class, sala)).isZero();
	}

	/** Reportar, ver, resolver, ocultar o restaurar lo de la otra organización: 404, y el dato queda como estaba. */
	@Test
	void los_mensajes_y_los_reportes_de_otra_organizacion_no_se_reportan_ni_se_moderan() {
		Curso uno = Chat.curso(organizations.create());
		Curso dos = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(uno, "Beta");
		UUID sala = salaId(uno.alumno(), uno.cohorte().id());
		UUID mensaje = mandarId(uno.alumno(), sala, "mensaje de uno");
		UUID reporte = id(reportar(beta.client(), mensaje, "SPAM", null).expectStatus().isCreated());

		for (RestTestClient ajeno : List.of(dos.alumno(), dos.docente(), dos.escuela().as(Role.ADMIN))) {
			problema(reportar(ajeno, mensaje, "SPAM", null), 404, "not-found");
		}
		for (RestTestClient moderadorAjeno : List.of(dos.docente(), dos.escuela().as(Role.ADMIN))) {
			problema(reportes(moderadorAjeno, uno.cohorte().id(), ""), 404, "not-found");
			problema(resolver(moderadorAjeno, reporte, "RESOLVED", "intruso"), 404, "not-found");
			problema(ocultar(moderadorAjeno, mensaje, "intruso"), 404, "not-found");
			problema(restaurar(moderadorAjeno, mensaje), 404, "not-found");
		}
		assertThat(jdbc.queryForObject("SELECT hidden FROM chat_message WHERE id = ?", Boolean.class, mensaje)).isFalse();
		assertThat(jdbc.queryForObject("SELECT status FROM chat_report WHERE id = ?", String.class, reporte)).isEqualTo("PENDING");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_moderation_action WHERE room_id = ?", Integer.class, sala))
				.isZero();
		// El personal de la organización propietaria sí lo ve: el 404 es por la organización, no por el dato.
		assertThat(items(reportes(uno.docente(), uno.cohorte().id(), ""))).hasSize(1);
	}

	/** Abrir un directo con una cuenta de la otra organización, o bloquearla: 404; ni un directo ni un bloqueo quedan. */
	@Test
	void un_directo_o_un_bloqueo_con_una_cuenta_de_otra_organizacion_es_404() {
		Curso uno = Chat.curso(organizations.create());
		Curso dos = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(uno, "Beta");
		UUID directo = directo(uno.alumno(), beta.id());
		mandar(uno.alumno(), directo, "privado de uno");

		problema(abrir(dos.alumno(), uno.alumnoId()), 404, "not-found");
		problema(abrir(dos.docente(), uno.alumnoId()), 404, "not-found");
		problema(abrir(uno.alumno(), dos.alumnoId()), 404, "not-found");
		problema(bloquear(dos.alumno(), uno.alumnoId()), 404, "not-found");
		problema(bloquear(uno.alumno(), dos.alumnoId()), 404, "not-found");
		for (RestTestClient ajeno : List.of(dos.alumno(), dos.docente(), dos.escuela().as(Role.ADMIN))) {
			problema(salaPorId(ajeno, directo), 404, "not-found");
			problema(mensajes(ajeno, directo, ""), 404, "not-found");
			problema(enviar(ajeno, directo, "intruso"), 404, "not-found");
			problema(leido(ajeno, directo, 1), 404, "not-found");
		}
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_room WHERE kind = 'DIRECT' AND organization_id = ?",
				Integer.class, dos.escuela().id())).isZero();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_block WHERE organization_id IN (?, ?)", Integer.class,
				uno.escuela().id(), dos.escuela().id())).isZero();
	}

	/** Cada organización ve solo lo suyo en sus listas, sus no leídos, sus bloqueos y sus reportes. */
	@Test
	void las_listas_de_cada_organizacion_traen_solo_lo_suyo() {
		Curso uno = Chat.curso(organizations.create());
		Curso dos = Chat.curso(organizations.create());
		UUID salaUno = salaId(uno.alumno(), uno.cohorte().id());
		UUID salaDos = salaId(dos.alumno(), dos.cohorte().id());
		Cuenta betaUno = chat.alumno(uno, "BetaUno");
		Cuenta betaDos = chat.alumno(dos, "BetaDos");
		UUID directoUno = directo(uno.alumno(), betaUno.id());
		UUID directoDos = directo(dos.alumno(), betaDos.id());
		mandar(uno.docente(), salaUno, "uno");
		mandar(dos.docente(), salaDos, "dos");
		mandar(betaUno.client(), directoUno, "directo uno");
		mandar(betaDos.client(), directoDos, "directo dos");
		bloquear(uno.alumno(), betaUno.id()).expectStatus().isNoContent();
		UUID mensajeUno = mandarId(uno.alumno(), salaUno, "reportable uno");
		UUID mensajeDos = mandarId(dos.alumno(), salaDos, "reportable dos");
		UUID reporteUno = id(reportar(betaUno.client(), mensajeUno, "SPAM", null).expectStatus().isCreated());
		UUID reporteDos = id(reportar(betaDos.client(), mensajeDos, "SPAM", null).expectStatus().isCreated());

		assertThat(ids(items(salas(uno.alumno(), "size=100").expectStatus().isOk()))).containsExactlyInAnyOrder(salaUno,
				directoUno);
		assertThat(ids(items(salas(dos.alumno(), "size=100").expectStatus().isOk()))).containsExactlyInAnyOrder(salaDos,
				directoDos);
		assertThat(ids(items(reportes(uno.docente(), uno.cohorte().id(), "")))).containsExactly(reporteUno);
		assertThat(ids(items(reportes(dos.docente(), dos.cohorte().id(), "")))).containsExactly(reporteDos);
		assertThat(list(bloqueos(uno.alumno()).expectStatus().isOk())).hasSize(1);
		assertThat(list(bloqueos(dos.alumno()).expectStatus().isOk())).isEmpty();
		assertThat(rooms(body(noLeidos(betaDos.client()).expectStatus().isOk()))).extracting(f -> f.get("roomId"))
				.containsExactlyInAnyOrder(salaDos.toString());
		// El total de no leídos suma solo lo de su organización: "dos" en la sala y "directo dos".
		assertThat(total(dos.alumno())).isEqualTo(2);
		// El administrador de cada una ve las salas de su organización, no las de la otra.
		assertThat(ids(items(salas(uno.escuela().as(Role.ADMIN), "size=100").expectStatus().isOk()))).doesNotContain(salaDos,
				directoDos);
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> rooms(Map<String, Object> pendiente) {
		return (List<Map<String, Object>>) pendiente.get("rooms");
	}
}
