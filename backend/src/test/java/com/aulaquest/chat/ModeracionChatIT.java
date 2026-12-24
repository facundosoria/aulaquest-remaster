package com.aulaquest.chat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import com.aulaquest.chat.Chat.Cuenta;
import com.aulaquest.chat.Chat.Curso;
import com.aulaquest.chat.Chat.Inscripto;
import com.aulaquest.chat.domain.port.MessageSeal;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.chat.Chat.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterios 15 a 18: reportar un mensaje de la sala, ver los reportes, ocultar y restaurar, resolver y descartar, el
 * registro de cada acción, y quién puede qué. Las carreras de moderadores y de reportes a la vez están en el final.
 */
@IntegrationTest
class ModeracionChatIT {

	private final TestOrganizations organizations;
	private final Chat chat;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final MessageSeal sello;

	@Autowired
	ModeracionChatIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			PlatformTransactionManager transactions, MessageSeal sello) {
		this.sello = sello;
		this.organizations = organizations;
		this.chat = new Chat(accounts, http);
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 15: OTHER sin comentario es 400, con comentario 201; repetirlo pendiente, 409; uno propio, 409. */
	@Test
	void un_miembro_reporta_un_mensaje_ajeno_y_solo_una_vez_mientras_siga_pendiente() {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID ajeno = mandarId(curso.docente(), sala, "un mensaje <b>del</b> docente");
		UUID propio = mandarId(curso.alumno(), sala, "uno mío");

		problema(reportar(curso.alumno(), ajeno, "OTHER", null), 400, "validation-error");
		problema(reportar(curso.alumno(), ajeno, "OTHER", "   "), 400, "validation-error");
		problema(reportar(curso.alumno(), ajeno, null, "sin motivo"), 400, "validation-error");
		problema(reportar(curso.alumno(), ajeno, "NO_ES_UN_MOTIVO", null), 400, "validation-error");
		Map<String, Object> creado = body(reportar(curso.alumno(), ajeno, "OTHER", "no me gustó").expectStatus().isCreated());
		assertThat(creado).containsEntry("status", "PENDING").containsEntry("reason", "OTHER")
				.containsEntry("comment", "no me gustó").containsEntry("cohortId", curso.cohorte().id().toString())
				.containsEntry("roomId", sala.toString()).containsEntry("resolutionNotes", null)
				.containsEntry("resolvedBy", null);
		assertThat(mensaje(creado)).containsEntry("id", ajeno.toString()).containsEntry("body", "un mensaje <b>del</b> docente")
				.containsEntry("hidden", false);
		assertThat(persona(creado, "reporter")).containsEntry("id", curso.alumnoId().toString());

		problema(reportar(curso.alumno(), ajeno, "SPAM", null), 409, "conflict");
		problema(reportar(curso.alumno(), propio, "SPAM", null), 409, "conflict");
		// Otro miembro sí puede reportar el mismo mensaje, y sin comentario con un motivo que no es OTHER.
		reportar(beta.client(), ajeno, "SPAM", null).expectStatus().isCreated();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_report WHERE message_id = ?", Integer.class, ajeno))
				.isEqualTo(2);
	}

	/** Criterio 15: uno de un directo es 404 (también para sus dos cuentas), y quien no es de la sala no reporta. */
	@Test
	void un_mensaje_de_un_directo_no_se_reporta_y_quien_no_es_de_la_sala_tampoco() {
		TestOrganization escuela = organizations.create();
		Curso curso = Chat.curso(escuela);
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID directo = directo(curso.alumno(), beta.id());
		UUID enDirecto = mandarId(curso.alumno(), directo, "en privado");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID enSala = mandarId(curso.alumno(), sala, "en la sala");
		Cuenta deOtra = chat.cuenta(escuela, Role.STUDENT, "DeOtra");
		Cuenta pendiente = chat.cuenta(escuela, Role.STUDENT, "Pendiente");
		Chat.pendiente(pendiente.client(), curso.cohorte());

		problema(reportar(beta.client(), enDirecto, "SPAM", null), 404, "not-found");
		problema(reportar(curso.docente(), enDirecto, "SPAM", null), 404, "not-found");
		problema(reportar(beta.client(), UUID.randomUUID(), "SPAM", null), 404, "not-found");
		problema(reportar(deOtra.client(), enSala, "SPAM", null), 403, "forbidden");
		problema(reportar(pendiente.client(), enSala, "SPAM", null), 403, "forbidden");
		problema(reportar(escuela.as(Role.ADMIN), enSala, "SPAM", null), 403, "forbidden");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_report WHERE organization_id = ?", Integer.class,
				escuela.id())).isZero();
	}

	/** Tope del comentario, del motivo de ocultar y de las notas: 500 pasan, 501 son 400, y no hay controles. */
	@Test
	void el_comentario_el_motivo_y_las_notas_tienen_tope_en_500() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID mensaje = mandarId(curso.alumno(), sala, "mensaje");
		Cuenta beta = chat.alumno(curso, "Beta");

		problema(reportar(beta.client(), mensaje, "OTHER", texto(501)), 400, "validation-error");
		problema(reportar(beta.client(), mensaje, "OTHER", "con control \u0007"), 400, "validation-error");
		UUID reporte = id(reportar(beta.client(), mensaje, "OTHER", texto(500)).expectStatus().isCreated());

		problema(ocultar(curso.docente(), mensaje, texto(501)), 400, "validation-error");
		problema(ocultar(curso.docente(), mensaje, null), 400, "validation-error");
		problema(ocultar(curso.docente(), mensaje, "   "), 400, "validation-error");
		ocultar(curso.docente(), mensaje, texto(500)).expectStatus().isOk();

		problema(resolver(curso.docente(), reporte, "RESOLVED", texto(501)), 400, "validation-error");
		problema(resolver(curso.docente(), reporte, "RESOLVED", "con control \u0007"), 400, "validation-error");
		resolver(curso.docente(), reporte, "RESOLVED", texto(500)).expectStatus().isOk();
	}

	/** Criterio 16: oculto, los alumnos lo ven sin texto, el autor y los moderadores entero, y no cuenta como no leído. */
	@Test
	void lo_oculto_se_ve_sin_texto_salvo_para_su_autor_y_los_moderadores_y_restaurarlo_lo_devuelve() {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		mandar(curso.docente(), sala, "uno");
		UUID malo = mandarId(curso.alumno(), sala, "un insulto");
		mandar(curso.docente(), sala, "dos");
		assertThat(total(beta.client())).isEqualTo(3);

		Map<String, Object> oculto = body(ocultar(curso.docente(), malo, "ofensivo").expectStatus().isOk());
		assertThat(oculto).containsEntry("hidden", true).containsEntry("body", "un insulto");

		// Un alumno: sin texto y sin contar. El autor, entero. El docente y el administrador, entero.
		assertThat(list(mensajes(beta.client(), sala, "").expectStatus().isOk()).get(1)).containsEntry("id", malo.toString())
				.containsEntry("hidden", true).containsEntry("body", null);
		assertThat(total(beta.client())).isEqualTo(2);
		for (RestTestClient quien : List.of(curso.alumno(), curso.docente(), curso.escuela().as(Role.ADMIN))) {
			assertThat(list(mensajes(quien, sala, "").expectStatus().isOk()).get(1)).containsEntry("hidden", true)
					.containsEntry("body", "un insulto");
		}
		assertThat(jdbc.queryForObject("SELECT hidden FROM chat_message WHERE id = ?", Boolean.class, malo)).isTrue();

		// Restaurado: todos lo ven y vuelve a contar.
		assertThat(body(restaurar(curso.docente(), malo).expectStatus().isOk())).containsEntry("hidden", false)
				.containsEntry("body", "un insulto");
		assertThat(list(mensajes(beta.client(), sala, "").expectStatus().isOk()).get(1)).containsEntry("hidden", false)
				.containsEntry("body", "un insulto");
		assertThat(total(beta.client())).isEqualTo(3);
	}

	/** Ocultar dos veces o restaurar uno visible es 200 y no deja un segundo registro; un mensaje que no existe, 404. */
	@Test
	void ocultar_o_restaurar_dos_veces_no_cambia_nada_ni_registra_dos_veces() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID mensaje = mandarId(curso.alumno(), sala, "mensaje");

		restaurar(curso.docente(), mensaje).expectStatus().isOk();
		ocultar(curso.docente(), mensaje, "primero").expectStatus().isOk();
		ocultar(curso.docente(), mensaje, "segundo").expectStatus().isOk();

		assertThat(acciones(mensaje)).containsExactly(Map.of("action", "HIDE", "reason", "primero"));
		problema(ocultar(curso.docente(), UUID.randomUUID(), "x"), 404, "not-found");
		problema(restaurar(curso.docente(), UUID.randomUUID()), 404, "not-found");
	}

	/** Un mensaje de un directo no se oculta: 404 para todos, también el administrador. */
	@Test
	void un_mensaje_de_un_directo_no_se_oculta() {
		TestOrganization escuela = organizations.create();
		Curso curso = Chat.curso(escuela);
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID directo = directo(curso.alumno(), beta.id());
		UUID enDirecto = mandarId(curso.alumno(), directo, "privado");

		for (RestTestClient quien : List.of(curso.docente(), escuela.as(Role.ADMIN))) {
			problema(ocultar(quien, enDirecto, "no corresponde"), 404, "not-found");
			problema(restaurar(quien, enDirecto), 404, "not-found");
		}
		// Los participantes no moderan: sin el permiso, 403.
		problema(ocultar(beta.client(), enDirecto, "no corresponde"), 403, "forbidden");
		assertThat(jdbc.queryForObject("SELECT hidden FROM chat_message WHERE id = ?", Boolean.class, enDirecto)).isFalse();
	}

	/**
	 * Criterio 17: el docente de solo lectura, el alumno y quien no tiene papel en la cohorte reciben 403 al ocultar, ver
	 * los reportes o resolver; el administrador sin papel, el gestor y el docente con papel, 200.
	 */
	@Test
	void solo_modera_el_personal_con_papel_de_gestor_o_docente_y_el_administrador() {
		TestOrganization escuela = organizations.create();
		Curso curso = Chat.curso(escuela);
		Cuenta lectora = chat.docente(curso, "Lectora", "PROFESSOR_READ_ONLY");
		Cuenta gestora = chat.docente(curso, "Gestora", "GESTOR");
		Cuenta ajena = chat.cuenta(escuela, Role.PROFESSOR, "Ajena");
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID mensaje = mandarId(curso.alumno(), sala, "mensaje");
		UUID reporte = id(reportar(beta.client(), mensaje, "SPAM", null).expectStatus().isCreated());
		UUID cohorte = curso.cohorte().id();

		for (RestTestClient sinPermiso : List.of(lectora.client(), curso.alumno(), beta.client(), ajena.client(),
				escuela.as(Role.GESTOR))) {
			problema(ocultar(sinPermiso, mensaje, "no puedo"), 403, "forbidden");
			problema(restaurar(sinPermiso, mensaje), 403, "forbidden");
			problema(reportes(sinPermiso, cohorte, ""), 403, "forbidden");
			problema(resolver(sinPermiso, reporte, "DISMISSED", "no puedo"), 403, "forbidden");
		}
		assertThat(jdbc.queryForObject("SELECT hidden FROM chat_message WHERE id = ?", Boolean.class, mensaje)).isFalse();
		assertThat(jdbc.queryForObject("SELECT status FROM chat_report WHERE id = ?", String.class, reporte))
				.isEqualTo("PENDING");

		// El docente de solo lectura sí lee y escribe en la sala, y reporta.
		mandar(lectora.client(), sala, "leo y escribo");
		reportar(lectora.client(), mensaje, "SPAM", null).expectStatus().isCreated();

		for (RestTestClient modera : List.of(curso.docente(), gestora.client(), escuela.as(Role.ADMIN))) {
			assertThat(items(reportes(modera, cohorte, "")).size()).isPositive();
			ocultar(modera, mensaje, "moderando").expectStatus().isOk();
			restaurar(modera, mensaje).expectStatus().isOk();
		}
		resolver(escuela.as(Role.ADMIN), reporte, "DISMISSED", "sin papel pero administrador").expectStatus().isOk();
	}

	/** Criterio 18: resolver con notas queda resuelto; sin notas, 400; descartar; cerrado, 409; y el registro. */
	@Test
	void un_moderador_resuelve_o_descarta_un_reporte_con_notas_y_queda_registrado() {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID mensaje = mandarId(curso.alumno(), sala, "mensaje");
		UUID otro = mandarId(curso.alumno(), sala, "otro mensaje");
		UUID uno = id(reportar(beta.client(), mensaje, "OFFENSIVE", null).expectStatus().isCreated());
		UUID dos = id(reportar(beta.client(), otro, "SPAM", "es publicidad").expectStatus().isCreated());
		UUID docenteId = curso.escuela().user(Role.PROFESSOR).id();

		problema(resolver(curso.docente(), uno, "RESOLVED", null), 400, "validation-error");
		problema(resolver(curso.docente(), uno, "RESOLVED", "   "), 400, "validation-error");
		problema(resolver(curso.docente(), uno, "PENDING", "no es un cierre"), 400, "validation-error");
		problema(resolver(curso.docente(), uno, null, "sin estado"), 400, "validation-error");
		problema(resolver(curso.docente(), UUID.randomUUID(), "RESOLVED", "no existe"), 404, "not-found");

		Map<String, Object> resuelto = body(resolver(curso.docente(), uno, "RESOLVED", "se habló con el alumno")
				.expectStatus().isOk());
		assertThat(resuelto).containsEntry("status", "RESOLVED").containsEntry("resolutionNotes", "se habló con el alumno")
				.containsKey("resolvedAt");
		assertThat(persona(resuelto, "resolvedBy")).containsEntry("id", docenteId.toString());
		assertThat(body(resolver(curso.docente(), dos, "DISMISSED", "no corresponde").expectStatus().isOk()))
				.containsEntry("status", "DISMISSED");
		problema(resolver(curso.docente(), uno, "DISMISSED", "otra vez"), 409, "conflict");

		assertThat(jdbc.queryForList("SELECT action, reason, actor_id, report_id FROM chat_moderation_action"
				+ " WHERE room_id = ? ORDER BY created_at, id", sala)).extracting(f -> f.get("action"))
				.containsExactlyInAnyOrder("RESOLVE_REPORT", "DISMISS_REPORT");
		Map<String, Object> registro = jdbc.queryForMap("SELECT id, organization_id, message_id, action, reason_sealed,"
				+ " actor_id, report_id FROM chat_moderation_action WHERE action = 'RESOLVE_REPORT' AND room_id = ?", sala);
		assertThat(registro).containsEntry("message_id", mensaje);
		assertThat(motivo(registro)).isEqualTo("se habló con el alumno");
		assertThat(registro)
				.containsEntry("actor_id", docenteId).containsEntry("report_id", uno);

		// Cerrado el reporte, el mismo miembro puede volver a reportar el mensaje.
		reportar(beta.client(), mensaje, "OFFENSIVE", null).expectStatus().isCreated();
	}

	/** Los reportes de la cohorte: los pendientes por defecto, filtrados por estado, el más nuevo primero y paginados. */
	@Test
	void la_lista_de_reportes_es_de_la_cohorte_filtra_por_estado_y_se_pagina() {
		TestOrganization escuela = organizations.create();
		Curso curso = Chat.curso(escuela);
		Cohorte otra = Chat.cohorteActiva(curso.docente());
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID salaOtra = salaId(curso.docente(), otra.id());
		UUID primero = mandarId(curso.alumno(), sala, "primero");
		UUID segundo = mandarId(curso.alumno(), sala, "segundo");
		UUID tercero = mandarId(curso.alumno(), sala, "tercero");
		UUID r1 = id(reportar(beta.client(), primero, "SPAM", null).expectStatus().isCreated());
		UUID r2 = id(reportar(beta.client(), segundo, "SPAM", null).expectStatus().isCreated());
		UUID r3 = id(reportar(beta.client(), tercero, "SPAM", null).expectStatus().isCreated());
		Cuenta deOtra = chat.cuenta(escuela, Role.STUDENT, "DeOtra");
		Chat.validado(curso.docente(), deOtra.client(), otra, "L-OTRA02");
		UUID enOtra = mandarId(curso.docente(), salaOtra, "de la otra cohorte");
		UUID deLaOtra = id(reportar(deOtra.client(), enOtra, "SPAM", null).expectStatus().isCreated());
		jdbc.update("UPDATE chat_report SET created_at = ? WHERE id = ?", java.sql.Timestamp.from(Instant.now().minusSeconds(30)), r1);
		jdbc.update("UPDATE chat_report SET created_at = ? WHERE id = ?", java.sql.Timestamp.from(Instant.now().minusSeconds(20)), r2);
		jdbc.update("UPDATE chat_report SET created_at = ? WHERE id = ?", java.sql.Timestamp.from(Instant.now().minusSeconds(10)), r3);
		resolver(curso.docente(), r2, "RESOLVED", "listo").expectStatus().isOk();

		assertThat(ids(items(reportes(curso.docente(), curso.cohorte().id(), "")))).containsExactly(r3, r1);
		assertThat(ids(items(reportes(curso.docente(), curso.cohorte().id(), "status=RESOLVED")))).containsExactly(r2);
		assertThat(items(reportes(curso.docente(), curso.cohorte().id(), "status=DISMISSED"))).isEmpty();
		Map<String, Object> pagina = body(reportes(curso.docente(), curso.cohorte().id(), "page=1&size=1").expectStatus().isOk());
		assertThat(pagina).containsEntry("totalItems", 2).containsEntry("page", 1).containsEntry("size", 1);
		problema(reportes(curso.docente(), curso.cohorte().id(), "status=OTRO"), 400, "validation-error");
		problema(reportes(curso.docente(), curso.cohorte().id(), "size=101"), 400, "validation-error");
		// Lo de otra cohorte no aparece, y una cohorte que no existe es 404.
		assertThat(ids(items(reportes(curso.docente(), otra.id(), "")))).containsExactly(deLaOtra);
		problema(reportes(curso.docente(), UUID.randomUUID(), ""), 404, "not-found");
	}

	/** El reporte lleva el texto entero del mensaje para el moderador, aunque esté oculto; quien reportó lo ve sin texto. */
	@Test
	void el_moderador_ve_el_texto_de_un_mensaje_oculto_en_el_reporte_y_quien_reporto_no() {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID mensaje = mandarId(curso.alumno(), sala, "texto reportado");
		reportar(beta.client(), mensaje, "OFFENSIVE", null).expectStatus().isCreated();
		ocultar(curso.docente(), mensaje, "ofensivo").expectStatus().isOk();

		Map<String, Object> deLaLista = items(reportes(curso.docente(), curso.cohorte().id(), "")).get(0);
		assertThat(mensaje(deLaLista)).containsEntry("body", "texto reportado").containsEntry("hidden", true);
		// Otro miembro que reporta lo mismo ya oculto: la respuesta no le devuelve el texto.
		Cuenta gamma = chat.alumno(curso, "Gamma");
		Map<String, Object> creado = body(reportar(gamma.client(), mensaje, "SPAM", null).expectStatus().isCreated());
		assertThat(mensaje(creado)).containsEntry("body", null).containsEntry("hidden", true);
	}

	/** Moderar una cohorte archivada se puede: la sala deja de escribirse, no de limpiarse. */
	@Test
	void en_una_cohorte_archivada_se_reporta_se_oculta_y_se_resuelve() {
		Curso curso = Chat.curso(organizations.create());
		Inscripto beta = chat.inscripto(curso, "Beta");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID mensaje = mandarId(curso.alumno(), sala, "antes del archivo");
		UUID deDocente = mandarId(curso.docente(), sala, "del docente, antes del archivo");
		UUID previo = id(reportar(beta.cuenta().client(), mensaje, "SPAM", null).expectStatus().isCreated());
		Chat.archivar(curso.docente(), curso.cohorte(), curso.inscripcion(), beta.inscripcion());

		problema(enviar(curso.alumno(), sala, "ya no"), 409, "chat-read-only");
		ocultar(curso.docente(), mensaje, "limpieza del historial").expectStatus().isOk();
		resolver(curso.docente(), previo, "RESOLVED", "cerrado al archivar").expectStatus().isOk();
		// Un miembro de la sala archivada también reporta.
		reportar(curso.alumno(), deDocente, "SPAM", null).expectStatus().isCreated();
	}

	// --- carreras --------------------------------------------------------------------------------------------------------

	/** El mismo miembro reporta el mismo mensaje a la vez: uno entra y los demás son 409. */
	@Test
	void reportar_el_mismo_mensaje_a_la_vez_deja_un_solo_reporte_pendiente() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID mensaje = mandarId(curso.alumno(), sala, "mensaje");

		List<Integer> estados = simultaneos(List.of(beta.client(), beta.client(), beta.client(), beta.client()),
				cliente -> reportar(cliente, mensaje, "SPAM", null));

		assertThat(estados).containsOnly(201, 409).containsOnlyOnce(201);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_report WHERE message_id = ?", Integer.class, mensaje))
				.isEqualTo(1);
	}

	/**
	 * Cuatro moderadores ocultan el mismo mensaje a la vez: un cambio y un solo registro. El test toma la fila del mensaje,
	 * deja que los cuatro pedidos queden esperándola y la suelta: cada uno lee el mensaje después de esperar. Sin ese
	 * bloqueo no esperan, y cada uno vería el mensaje visible y registraría su ocultamiento.
	 */
	@Test
	void ocultar_a_la_vez_deja_un_solo_registro() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		Cuenta gestora = chat.docente(curso, "Gestora", "GESTOR");
		Cuenta segunda = chat.docente(curso, "Segunda", "PROFESSOR");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID mensaje = mandarId(curso.alumno(), sala, "mensaje");
		List<RestTestClient> moderadores = List.of(curso.docente(), gestora.client(), segunda.client(),
				curso.escuela().as(Role.ADMIN));

		List<Integer> estados = conLaFilaTomada("SELECT id FROM chat_message WHERE id = ? FOR UPDATE", mensaje,
				"chat_message", moderadores, cliente -> ocultar(cliente, mensaje, "a la vez"));

		assertThat(estados).containsOnly(200);
		assertThat(acciones(mensaje)).hasSize(1);
	}

	/** Cuatro moderadores resuelven el mismo reporte a la vez: uno lo cierra y los demás son 409, con un solo registro. */
	@Test
	void resolver_a_la_vez_cierra_el_reporte_una_sola_vez() throws Exception {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");
		Cuenta gestora = chat.docente(curso, "Gestora", "GESTOR");
		Cuenta segunda = chat.docente(curso, "Segunda", "PROFESSOR");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID mensaje = mandarId(curso.alumno(), sala, "mensaje");
		UUID reporte = id(reportar(beta.client(), mensaje, "SPAM", null).expectStatus().isCreated());
		List<RestTestClient> moderadores = List.of(curso.docente(), gestora.client(), segunda.client(),
				curso.escuela().as(Role.ADMIN));

		List<Integer> estados = conLaFilaTomada("SELECT id FROM chat_report WHERE id = ? FOR UPDATE", reporte,
				"chat_report", moderadores, cliente -> resolver(cliente, reporte, "RESOLVED", "a la vez"));

		assertThat(estados).containsOnly(200, 409).containsOnlyOnce(200);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_moderation_action WHERE report_id = ?", Integer.class,
				reporte)).isEqualTo(1);
	}

	/**
	 * Toma la fila ({@code FOR UPDATE}) en su transacción, lanza un pedido de cada cliente, espera a que todos queden
	 * esperando esa tabla, suelta la fila y devuelve los estados HTTP.
	 */
	private List<Integer> conLaFilaTomada(String tomarFila, UUID id, String tabla, List<RestTestClient> clientes,
			Function<RestTestClient, RestTestClient.ResponseSpec> pedido) throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(clientes.size() + 1);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList(tomarFila, id);
				tomada.countDown();
				try {
					soltar.await(30, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			List<Future<Integer>> respuestas = new ArrayList<>();
			for (RestTestClient cliente : clientes) {
				respuestas.add(hilos.submit(() -> pedido.apply(cliente).returnResult(String.class).getStatus().value()));
			}
			for (int i = 0; i < 200 && esperando(tabla) < clientes.size(); i++) {
				Thread.sleep(25);
			}
			assertThat(esperando(tabla)).as("todos los pedidos esperan la fila").isEqualTo(clientes.size());
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			List<Integer> estados = new ArrayList<>();
			for (Future<Integer> respuesta : respuestas) {
				estados.add(respuesta.get(30, TimeUnit.SECONDS));
			}
			return estados;
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private int esperando(String tabla) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%" + tabla + "%'", Integer.class);
	}

	// --- ayudas ----------------------------------------------------------------------------------------------------------

	private List<Map<String, Object>> acciones(UUID mensaje) {
		return jdbc.queryForList("SELECT id, organization_id, message_id, actor_id, action, reason_sealed"
				+ " FROM chat_moderation_action WHERE message_id = ? ORDER BY created_at, id", mensaje).stream()
				.map(fila -> Map.<String, Object>of("action", fila.get("action"), "reason", motivo(fila))).toList();
	}

	/** El motivo se guarda cifrado y atado a su fila: se abre como lo abriría la aplicación. */
	private String motivo(Map<String, Object> fila) {
		return sello.open((String) fila.get("reason_sealed"), "chat_moderation_action.reason|" + fila.get("organization_id")
				+ "|" + fila.get("id") + "|" + fila.get("message_id") + "|" + fila.get("actor_id") + "|" + fila.get("action"))
				.orElseThrow();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> mensaje(Map<String, Object> reporte) {
		return (Map<String, Object>) reporte.get("message");
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> persona(Map<String, Object> reporte, String campo) {
		return (Map<String, Object>) reporte.get(campo);
	}
}
