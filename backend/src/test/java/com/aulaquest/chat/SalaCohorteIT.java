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
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.chat.Chat.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterios 1 a 3 y la parte de salas del 19: la sala de la cohorte según quién pide y en qué estado está la cohorte,
 * la lista de mis salas y cómo la cuenta deja de ver la sala en el acto cuando deja de cursar.
 */
@IntegrationTest
class SalaCohorteIT {

	private final TestOrganizations organizations;
	private final Chat chat;

	@Autowired
	SalaCohorteIT(TestOrganizations organizations, AccountService accounts, RestTestClient http) {
		this.organizations = organizations;
		this.chat = new Chat(accounts, http);
	}

	/** Criterio 1: el alumno validado recibe la sala (se crea la primera vez) y escribe: 201. */
	@Test
	void el_alumno_validado_recibe_la_sala_y_escribe() {
		Curso curso = Chat.curso(organizations.create());

		Map<String, Object> sala = body(sala(curso.alumno(), curso.cohorte().id()).expectStatus().isOk());

		assertThat(sala).containsEntry("kind", "COHORT").containsEntry("cohortId", curso.cohorte().id().toString())
				.containsEntry("canWrite", true).containsEntry("canModerate", false).containsEntry("lastSeq", 0)
				.containsEntry("unread", 0);
		assertThat(sala.get("readOnlyReason")).isNull();
		assertThat(sala.get("title")).isNotNull();
		UUID roomId = UUID.fromString((String) sala.get("id"));
		assertThat(mandar(curso.alumno(), roomId, "hola")).isEqualTo(1);
		assertThat(id(sala(curso.docente(), curso.cohorte().id()).expectStatus().isOk())).as("es la misma sala").isEqualTo(roomId);
	}

	/** Criterio 1: dos pedidos a la vez dejan una sola sala. */
	@Test
	void dos_pedidos_a_la_vez_dejan_una_sola_sala() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		List<RestTestClient> clientes = List.of(curso.alumno(), curso.docente(), chat.alumno(curso, "Uno").client(),
				chat.alumno(curso, "Dos").client(), chat.docente(curso, "Tres", "GESTOR").client(),
				chat.alumno(curso, "Cuatro").client());

		List<Integer> estados = simultaneos(clientes, cliente -> sala(cliente, curso.cohorte().id()));

		assertThat(estados).containsOnly(200);
		List<UUID> ids = clientes.stream().map(c -> salaId(c, curso.cohorte().id())).distinct().toList();
		assertThat(ids).hasSize(1);
	}

	/** Criterio 2: un alumno pendiente o retirado recibe 403; el docente de solo lectura la lee y escribe. */
	@Test
	void el_pendiente_y_el_retirado_no_entran_y_el_docente_de_solo_lectura_si() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.docente(), curso.cohorte().id());
		Cuenta pendiente = chat.cuenta(curso.escuela(), Role.STUDENT, "Pendiente");
		Chat.pendiente(pendiente.client(), curso.cohorte());
		Chat.Inscripto retirado = chat.inscripto(curso, "Retirado");
		assertThat(mandar(retirado.cuenta().client(), sala, "antes de irme")).isEqualTo(1);
		Chat.retirar(curso.docente(), retirado.inscripcion());

		for (RestTestClient fuera : List.of(pendiente.client(), retirado.cuenta().client())) {
			problema(sala(fuera, curso.cohorte().id()), 403, "forbidden");
			problema(salaPorId(fuera, sala), 403, "forbidden");
			problema(mensajes(fuera, sala, ""), 403, "forbidden");
			problema(enviar(fuera, sala, "sigo acá"), 403, "forbidden");
			problema(leido(fuera, sala, 1), 403, "forbidden");
		}

		Cuenta lectora = chat.docente(curso, "Lectora", "PROFESSOR_READ_ONLY");
		Map<String, Object> vista = body(sala(lectora.client(), curso.cohorte().id()).expectStatus().isOk());
		assertThat(vista).containsEntry("canWrite", true).containsEntry("canModerate", false);
		assertThat(mandar(lectora.client(), sala, "soy de solo lectura en la cohorte, no en el chat")).isEqualTo(2);
	}

	/** Quien deja de cursar deja de ver la sala en el acto: sin copia ni evento que se pueda perder. */
	@Test
	void quien_se_retira_deja_de_ver_la_sala_en_el_acto() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		assertThat(mandar(curso.alumno(), sala, "hola")).isEqualTo(1);

		Chat.retirar(curso.docente(), curso.inscripcion());

		problema(salaPorId(curso.alumno(), sala), 403, "forbidden");
		problema(enviar(curso.alumno(), sala, "hola otra vez"), 403, "forbidden");
		assertThat(items(salas(curso.alumno(), ""))).as("tampoco la lista").isEmpty();
		assertThat(total(curso.alumno())).isZero();
	}

	/** Criterio 3: en borrador la ve el personal con papel; cualquier otra cuenta, salvo el administrador, recibe 403. */
	@Test
	void en_borrador_la_ve_el_personal_y_el_administrador_y_nadie_mas() {
		var escuela = organizations.create();
		var docente = escuela.as(Role.PROFESSOR);
		Cohorte borrador = cohorteEnBorrador(docente);
		Cuenta otroDocente = chat.cuenta(escuela, Role.PROFESSOR, "Ajeno");
		Cuenta alumno = chat.cuenta(escuela, Role.STUDENT, "Curioso");

		Map<String, Object> deDocente = body(sala(docente, borrador.id()).expectStatus().isOk());
		assertThat(deDocente).containsEntry("canWrite", true).containsEntry("canModerate", true);
		UUID sala = UUID.fromString((String) deDocente.get("id"));
		assertThat(mandar(docente, sala, "armando la sala")).isEqualTo(1);

		problema(Chat.sala(alumno.client(), borrador.id()), 403, "forbidden");
		problema(Chat.sala(otroDocente.client(), borrador.id()), 403, "forbidden");
		problema(Chat.sala(escuela.as(Role.GESTOR), borrador.id()), 403, "forbidden");
		problema(salaPorId(alumno.client(), sala), 403, "forbidden");
		Map<String, Object> deAdmin = body(Chat.sala(escuela.as(Role.ADMIN), borrador.id()).expectStatus().isOk());
		assertThat(deAdmin).containsEntry("canWrite", false).containsEntry("canModerate", true);
		assertThat(deAdmin.get("readOnlyReason")).isNull();
	}

	/** Criterio 3: archivada, leer anda y escribir da 409 {@code chat-read-only} con su motivo. */
	@Test
	void archivada_se_lee_y_no_se_escribe() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		mandar(curso.alumno(), sala, "antes del archivo");
		Chat.archivar(curso.docente(), curso.cohorte(), curso.inscripcion());

		Map<String, Object> vista = body(salaPorId(curso.alumno(), sala).expectStatus().isOk());
		assertThat(vista).containsEntry("canWrite", false).containsEntry("readOnlyReason", "COHORT_ARCHIVED");
		assertThat(list(mensajes(curso.alumno(), sala, "").expectStatus().isOk())).hasSize(1);
		curso.alumno().post().uri(BASE + "/rooms/{id}/messages", sala).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
				.body(Map.of("body", "tarde")).exchange().expectStatus().isEqualTo(409).expectBody()
				.jsonPath("$.type").isEqualTo(PROBLEM + "chat-read-only").jsonPath("$.reason").isEqualTo("COHORT_ARCHIVED");
		problema(enviar(curso.docente(), sala, "ni el docente"), 409, "chat-read-only");
		assertThat(list(mensajes(curso.alumno(), sala, "").expectStatus().isOk())).hasSize(1);
		// Leer lo que falta sigue andando: marcar leído no es escribir en la sala.
		leido(curso.docente(), sala, 1).expectStatus().isOk();
	}

	/** Criterio 3: dada de baja, no existe (404), también para quien tenía la sala. */
	@Test
	void dada_de_baja_no_existe() {
		var escuela = organizations.create();
		var docente = escuela.as(Role.PROFESSOR);
		Cohorte borrador = cohorteEnBorrador(docente);
		UUID sala = salaId(docente, borrador.id());

		darDeBaja(docente, new Cohorte(borrador.id(), null));

		problema(Chat.sala(docente, borrador.id()), 404, "not-found");
		problema(salaPorId(docente, sala), 404, "not-found");
		problema(Chat.sala(escuela.as(Role.ADMIN), borrador.id()), 404, "not-found");
		problema(Chat.sala(docente, UUID.randomUUID()), 404, "not-found");
		assertThat(items(salas(docente, ""))).isEmpty();
	}

	/** Criterio 19 (parte de salas): la lista de mis salas trae las de mis cohortes, con lo que puedo hacer en cada una. */
	@Test
	void la_lista_trae_las_salas_de_mis_cohortes_y_lo_que_puedo_hacer_en_cada_una() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.docente(), curso.cohorte().id());
		mandar(curso.docente(), sala, "bienvenidos");

		List<Map<String, Object>> deAlumno = items(salas(curso.alumno(), ""));
		List<Map<String, Object>> deDocente = items(salas(curso.docente(), ""));

		assertThat(deAlumno).hasSize(1);
		assertThat(deAlumno.get(0)).containsEntry("id", sala.toString()).containsEntry("canWrite", true)
				.containsEntry("canModerate", false).containsEntry("unread", 1).containsEntry("lastSeq", 1);
		assertThat(deDocente).hasSize(1);
		assertThat(deDocente.get(0)).containsEntry("canModerate", true).containsEntry("unread", 0);
		assertThat(items(salas(curso.escuela().as(Role.ADMIN), "")))
				.as("el administrador que no es miembro no tiene salas propias").isEmpty();
	}

	/** La lista de un alumno sin sala creada todavía la crea (una vez) y la muestra. */
	@Test
	void la_lista_crea_la_sala_que_todavia_no_existia() {
		Curso curso = Chat.curso(organizations.create());

		List<Map<String, Object>> primera = items(salas(curso.alumno(), ""));
		List<Map<String, Object>> segunda = items(salas(curso.alumno(), ""));

		assertThat(primera).hasSize(1);
		assertThat(segunda.get(0).get("id")).isEqualTo(primera.get(0).get("id"));
	}

	@Test
	void la_pagina_y_el_tamano_tienen_tope() {
		Curso curso = Chat.curso(organizations.create());

		problema(salas(curso.alumno(), "size=101"), 400, "validation-error");
		problema(salas(curso.alumno(), "size=0"), 400, "validation-error");
		problema(salas(curso.alumno(), "page=-1"), 400, "validation-error");
		problema(salas(curso.alumno(), "page=2147483647&size=100"), 400, "validation-error");
		assertThat(items(salas(curso.alumno(), "size=100"))).hasSize(1);
		assertThat(items(salas(curso.alumno(), "page=1&size=1"))).isEmpty();
	}

	/** Una sala o una cohorte que no es de la organización de quien pide es 404, no 403. */
	@Test
	void una_sala_de_otra_organizacion_es_404() {
		Curso mia = Chat.curso(organizations.create());
		Curso ajena = Chat.curso(organizations.create());
		UUID salaAjena = salaId(ajena.alumno(), ajena.cohorte().id());

		problema(sala(mia.alumno(), ajena.cohorte().id()), 404, "not-found");
		problema(salaPorId(mia.alumno(), salaAjena), 404, "not-found");
		problema(sala(mia.escuela().as(Role.ADMIN), ajena.cohorte().id()), 404, "not-found");
		problema(salaPorId(mia.escuela().as(Role.ADMIN), salaAjena), 404, "not-found");
		problema(mensajes(mia.alumno(), salaAjena, ""), 404, "not-found");
		problema(enviar(mia.alumno(), salaAjena, "hola"), 404, "not-found");
		problema(leido(mia.alumno(), salaAjena, 0), 404, "not-found");
	}

	/** El gestor y el administrador no son miembros de la sala de una cohorte ajena: solo el administrador la lee. */
	@Test
	void el_gestor_sin_papel_no_entra_y_el_administrador_lee_y_modera_sin_escribir() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		mandar(curso.alumno(), sala, "hola");

		problema(salaPorId(curso.escuela().as(Role.GESTOR), sala), 403, "forbidden");
		problema(Chat.sala(curso.escuela().as(Role.GESTOR), curso.cohorte().id()), 403, "forbidden");
		Map<String, Object> admin = body(salaPorId(curso.escuela().as(Role.ADMIN), sala).expectStatus().isOk());
		assertThat(admin).containsEntry("canWrite", false).containsEntry("canModerate", true).containsEntry("unread", 0);
		assertThat(list(mensajes(curso.escuela().as(Role.ADMIN), sala, "").expectStatus().isOk())).hasSize(1);
		problema(enviar(curso.escuela().as(Role.ADMIN), sala, "no tengo lugar"), 403, "forbidden");
		problema(leido(curso.escuela().as(Role.ADMIN), sala, 1), 403, "forbidden");
	}
}
