package com.aulaquest.chat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.chat.Chat.Cuenta;
import com.aulaquest.chat.Chat.Curso;
import com.aulaquest.chat.Chat.Inscripto;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.chat.Chat.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterios 11 a 14, la parte de directos del 10 y la parte de directos del 19: abrir un directo con quien se comparte
 * una cohorte activa, que se escribe mientras la compartan y nadie haya bloqueado a la otra, que nadie más lo ve y que
 * cada cuenta lleva sus bloqueos. Las carreras (abrir a la vez, bloquear mientras se espera la sala, el tope de 500 con
 * dos pedidos) están en {@link CarreraChatIT}.
 */
@IntegrationTest
class DirectosIT {

	private final TestOrganizations organizations;
	private final Chat chat;
	private final JdbcTemplate jdbc;

	@Autowired
	DirectosIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.chat = new Chat(accounts, http);
		this.jdbc = jdbc;
	}

	/** Criterio 11: dos alumnos de la misma cohorte activa abren un directo (201), otra vez el mismo (200). */
	@Test
	void dos_alumnos_de_la_misma_cohorte_abren_un_directo_y_abrirlo_otra_vez_devuelve_el_mismo() {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");

		Map<String, Object> nuevo = body(abrir(curso.alumno(), beta.id()).expectStatus().isCreated());
		UUID directo = UUID.fromString((String) nuevo.get("id"));
		assertThat(nuevo).containsEntry("kind", "DIRECT").containsEntry("cohortId", null).containsEntry("canWrite", true)
				.containsEntry("readOnlyReason", null).containsEntry("canModerate", false).containsEntry("lastSeq", 0)
				.containsEntry("title", "Otra Beta");
		assertThat(peer(nuevo)).containsEntry("id", beta.id().toString())
				.containsEntry("firstNames", "Otra").containsEntry("lastNames", "Beta");

		assertThat(id(abrir(curso.alumno(), beta.id()).expectStatus().isOk())).isEqualTo(directo);
		Map<String, Object> deBeta = body(abrir(beta.client(), curso.alumnoId()).expectStatus().isOk());
		assertThat(deBeta.get("id")).isEqualTo(directo.toString());
		assertThat(peer(deBeta)).containsEntry("id", curso.alumnoId().toString());
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_room WHERE kind = 'DIRECT'"
				+ " AND (account_low = ? OR account_high = ?)", Integer.class, beta.id(), beta.id())).isEqualTo(1);

		// Se escriben, y el otro lo ve.
		mandar(curso.alumno(), directo, "hola Beta");
		assertThat(list(mensajes(beta.client(), directo, "").expectStatus().isOk())).hasSize(1);
	}

	@Test
	void el_docente_abre_un_directo_con_su_alumno_y_el_alumno_con_su_docente() {
		Curso curso = Chat.curso(organizations.create());
		Cuenta otroDocente = chat.docente(curso, "Segundo", "PROFESSOR_READ_ONLY");

		UUID directo = id(abrir(curso.docente(), curso.alumnoId()).expectStatus().isCreated());
		assertThat(id(abrir(curso.alumno(), curso.escuela().user(Role.PROFESSOR).id()).expectStatus().isOk()))
				.isEqualTo(directo);
		mandar(curso.alumno(), directo, "profe, una duda");
		mandar(curso.docente(), directo, "decime");
		// El personal entre sí, también (cada uno tiene un papel en la cohorte activa).
		UUID entreDocentes = id(abrir(otroDocente.client(), curso.escuela().user(Role.PROFESSOR).id())
				.expectStatus().isCreated());
		mandar(otroDocente.client(), entreDocentes, "hola");
	}

	/** Criterio 11: con un alumno de otra cohorte, 403; consigo mismo, 400; cuentas que no existen o ajenas, 404. */
	@Test
	void sin_cohorte_activa_en_comun_no_se_abre_y_los_pedidos_mal_formados_se_rechazan() {
		TestOrganization escuela = organizations.create();
		Curso curso = Chat.curso(escuela);
		Cohorte otra = Chat.cohorteActiva(curso.docente());
		Cuenta deOtra = chat.cuenta(escuela, Role.STUDENT, "DeOtra");
		Chat.validado(curso.docente(), deOtra.client(), otra, "L-OTRA01");
		Cuenta pendiente = chat.cuenta(escuela, Role.STUDENT, "Pendiente");
		Chat.pendiente(pendiente.client(), curso.cohorte());
		Cuenta suelta = chat.cuenta(escuela, Role.STUDENT, "Suelta");

		problema(abrir(curso.alumno(), deOtra.id()), 403, "forbidden");
		problema(abrir(deOtra.client(), curso.alumnoId()), 403, "forbidden");
		problema(abrir(curso.alumno(), pendiente.id()), 403, "forbidden");
		problema(abrir(curso.alumno(), suelta.id()), 403, "forbidden");
		problema(abrir(curso.alumno(), curso.alumnoId()), 400, "validation-error");
		problema(post(curso.alumno(), BASE + "/directs", Map.of()), 400, "validation-error");
		problema(abrir(curso.alumno(), UUID.randomUUID()), 404, "not-found");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_room WHERE kind = 'DIRECT' AND organization_id = ?",
				Integer.class, escuela.id())).isZero();
	}

	/** Criterio 12: retirado de la única cohorte en común, el directo se lee y escribir da 409. */
	@Test
	void retirado_de_la_unica_cohorte_en_comun_el_directo_se_lee_y_no_se_escribe() {
		Curso curso = Chat.curso(organizations.create());
		Inscripto beta = chat.inscripto(curso, "Beta");
		UUID directo = directo(curso.alumno(), beta.cuenta().id());
		mandar(curso.alumno(), directo, "antes de la baja");

		Chat.retirar(curso.docente(), beta.inscripcion());

		for (RestTestClient quien : List.of(curso.alumno(), beta.cuenta().client())) {
			problema(enviar(quien, directo, "después"), 409, "chat-read-only");
			assertThat(body(enviar(quien, directo, "después").expectStatus().isEqualTo(409)))
					.containsEntry("reason", "NO_SHARED_ACTIVE_COHORT");
			assertThat(body(salaPorId(quien, directo).expectStatus().isOk())).containsEntry("canWrite", false)
					.containsEntry("readOnlyReason", "NO_SHARED_ACTIVE_COHORT");
			assertThat(list(mensajes(quien, directo, "").expectStatus().isOk())).hasSize(1);
		}
		// El alumno retirado ya no puede abrirlo de nuevo con alguien que no comparte cohorte: no hay directo nuevo.
		Cuenta gamma = chat.alumno(curso, "Gamma");
		problema(abrir(beta.cuenta().client(), gamma.id()), 403, "forbidden");
		assertThat(id(abrir(beta.cuenta().client(), curso.alumnoId()).expectStatus().isOk())).as("el que ya existe se devuelve")
				.isEqualTo(directo);
	}

	/** Criterio 12: una cohorte archivada no cuenta como "en común". */
	@Test
	void una_cohorte_archivada_no_cuenta_como_en_comun() {
		Curso curso = Chat.curso(organizations.create());
		Inscripto beta = chat.inscripto(curso, "Beta");
		UUID directo = directo(curso.alumno(), beta.cuenta().id());
		mandar(curso.alumno(), directo, "antes del archivo");

		Chat.archivar(curso.docente(), curso.cohorte(), curso.inscripcion(), beta.inscripcion());

		assertThat(body(enviar(curso.alumno(), directo, "después").expectStatus().isEqualTo(409)))
				.containsEntry("type", PROBLEM + "chat-read-only").containsEntry("reason", "NO_SHARED_ACTIVE_COHORT");
		assertThat(body(enviar(beta.cuenta().client(), directo, "después").expectStatus().isEqualTo(409)))
				.containsEntry("reason", "NO_SHARED_ACTIVE_COHORT");
		assertThat(list(mensajes(curso.alumno(), directo, "").expectStatus().isOk())).hasSize(1);
		// El docente, que sigue con su papel en la cohorte archivada, tampoco abre uno nuevo con ellos.
		problema(abrir(curso.docente(), curso.alumnoId()), 403, "forbidden");
	}

	/** Con dos cohortes en común, dejar una no corta el directo; dejar las dos, sí. */
	@Test
	void con_dos_cohortes_en_comun_el_directo_sigue_hasta_que_deja_de_haber_una_activa() {
		Curso curso = Chat.curso(organizations.create());
		Cohorte segunda = Chat.cohorteActiva(curso.docente());
		UUID deAlumnoEnSegunda = Chat.validado(curso.docente(), curso.alumno(), segunda, "L-SEG001");
		Inscripto beta = chat.inscripto(curso, "Beta");
		Chat.validado(curso.docente(), beta.cuenta().client(), segunda, "L-SEG002");
		UUID directo = directo(curso.alumno(), beta.cuenta().id());

		Chat.retirar(curso.docente(), curso.inscripcion());
		mandar(curso.alumno(), directo, "sigo, por la segunda");

		Chat.retirar(curso.docente(), deAlumnoEnSegunda);
		assertThat(body(enviar(curso.alumno(), directo, "ya no").expectStatus().isEqualTo(409)))
				.containsEntry("reason", "NO_SHARED_ACTIVE_COHORT");
	}

	/** Criterio 13: un bloqueo en cualquier sentido corta el directo; la sala de la cohorte sigue igual. */
	@Test
	void un_bloqueo_en_cualquier_sentido_corta_el_directo_y_la_sala_de_la_cohorte_sigue() {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID directo = directo(curso.alumno(), beta.id());
		mandar(curso.alumno(), directo, "antes del bloqueo");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());

		// A bloquea a B: ninguno de los dos escribe.
		bloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();
		for (RestTestClient quien : List.of(curso.alumno(), beta.client())) {
			assertThat(body(enviar(quien, directo, "bloqueado").expectStatus().isEqualTo(409)))
					.containsEntry("type", PROBLEM + "chat-read-only").containsEntry("reason", "BLOCKED");
			assertThat(body(salaPorId(quien, directo).expectStatus().isOk())).containsEntry("canWrite", false)
					.containsEntry("readOnlyReason", "BLOCKED");
			assertThat(list(mensajes(quien, directo, "").expectStatus().isOk())).as("se lee").hasSize(1);
		}
		// En la sala de la cohorte no cambia nada.
		mandar(curso.alumno(), sala, "en la sala sí");
		mandar(beta.client(), sala, "en la sala también");

		// Desbloqueado, vuelven a escribirse.
		desbloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();
		mandar(beta.client(), directo, "de nuevo");
		mandar(curso.alumno(), directo, "de nuevo yo");

		// B bloquea a A (el otro sentido): tampoco escribe ninguno.
		bloquear(beta.client(), curso.alumnoId()).expectStatus().isNoContent();
		assertThat(body(enviar(curso.alumno(), directo, "bloqueado al revés").expectStatus().isEqualTo(409)))
				.containsEntry("reason", "BLOCKED");
		assertThat(body(enviar(beta.client(), directo, "bloqueado al revés").expectStatus().isEqualTo(409)))
				.containsEntry("reason", "BLOCKED");
	}

	/** Criterio 13: con un bloqueo no se abre un directo nuevo (403), en ningún sentido. */
	@Test
	void con_un_bloqueo_no_se_abre_un_directo_nuevo() {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");

		bloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();
		problema(abrir(curso.alumno(), beta.id()), 403, "forbidden");
		problema(abrir(beta.client(), curso.alumnoId()), 403, "forbidden");

		desbloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();
		abrir(beta.client(), curso.alumnoId()).expectStatus().isCreated();
	}

	@Test
	void cada_cuenta_lleva_sus_bloqueos_y_bloquear_o_desbloquear_dos_veces_no_falla() {
		TestOrganization escuela = organizations.create();
		Curso curso = Chat.curso(escuela);
		Cuenta beta = chat.alumno(curso, "Beta");
		Cuenta gamma = chat.alumno(curso, "Gamma");

		bloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();
		bloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();
		bloquear(curso.alumno(), gamma.id()).expectStatus().isNoContent();
		List<Map<String, Object>> mios = list(bloqueos(curso.alumno()).expectStatus().isOk());
		assertThat(mios).extracting(b -> b.get("accountId")).containsExactly(gamma.id().toString(), beta.id().toString());
		assertThat(mios.get(1)).containsEntry("firstNames", "Otra").containsEntry("lastNames", "Beta")
				.containsKey("since");
		// Quien fue bloqueado no ve a quien lo bloqueó, ni puede desbloquearse.
		assertThat(list(bloqueos(beta.client()).expectStatus().isOk())).isEmpty();
		desbloquear(beta.client(), curso.alumnoId()).expectStatus().isNoContent();
		problema(abrir(beta.client(), curso.alumnoId()), 403, "forbidden");

		desbloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();
		desbloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();
		assertThat(list(bloqueos(curso.alumno()).expectStatus().isOk())).extracting(b -> b.get("accountId"))
				.containsExactly(gamma.id().toString());

		problema(bloquear(curso.alumno(), curso.alumnoId()), 400, "validation-error");
		problema(bloquear(curso.alumno(), UUID.randomUUID()), 404, "not-found");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_block WHERE organization_id = ?", Integer.class,
				escuela.id())).isEqualTo(1);
	}

	/** Hasta 500 bloqueos por cuenta: el 500 entra y el 501 es 409; con uno menos, vuelve a entrar. */
	@Test
	void hasta_500_bloqueos_por_cuenta() {
		TestOrganization escuela = organizations.create();
		Curso curso = Chat.curso(escuela);
		Cuenta beta = chat.alumno(curso, "Beta");
		Cuenta gamma = chat.alumno(curso, "Gamma");
		jdbc.update("INSERT INTO chat_block (id, organization_id, blocker_id, blocked_id, created_at)"
				+ " SELECT gen_random_uuid(), ?, ?, gen_random_uuid(), now() FROM generate_series(1, 499)", escuela.id(),
				curso.alumnoId());

		bloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();
		problema(bloquear(curso.alumno(), gamma.id()), 409, "conflict");
		bloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_block WHERE blocker_id = ?", Integer.class,
				curso.alumnoId())).isEqualTo(500);

		desbloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();
		bloquear(curso.alumno(), gamma.id()).expectStatus().isNoContent();
		// El tope es por cuenta: la otra bloquea sin problema.
		bloquear(beta.client(), gamma.id()).expectStatus().isNoContent();
	}

	/** Criterio 14: un tercero, incluido el administrador, recibe 404 del directo ajeno y de todo lo que cuelga de él. */
	@Test
	void un_tercero_incluido_el_administrador_recibe_404_del_directo_ajeno() {
		TestOrganization escuela = organizations.create();
		Curso curso = Chat.curso(escuela);
		Cuenta beta = chat.alumno(curso, "Beta");
		Cuenta tercero = chat.alumno(curso, "Tercero");
		UUID directo = directo(curso.alumno(), beta.id());
		mandar(curso.alumno(), directo, "privado");

		List<RestTestClient> ajenos = List.of(tercero.client(), curso.docente(), escuela.as(Role.ADMIN),
				escuela.as(Role.GESTOR));
		for (RestTestClient ajeno : ajenos) {
			problema(salaPorId(ajeno, directo), 404, "not-found");
			problema(mensajes(ajeno, directo, ""), 404, "not-found");
			problema(enviar(ajeno, directo, "intruso"), 404, "not-found");
			problema(leido(ajeno, directo, 1), 404, "not-found");
		}
		// No aparece en su lista ni cuenta en sus no leídos.
		for (RestTestClient ajeno : List.of(tercero.client(), escuela.as(Role.ADMIN))) {
			assertThat(ids(items(salas(ajeno, "size=100").expectStatus().isOk()))).doesNotContain(directo);
			assertThat(total(ajeno)).isZero();
		}
		assertThat(list(mensajes(beta.client(), directo, "").expectStatus().isOk())).hasSize(1);
	}

	/** Criterio 10, la parte de los directos: tres de la sala y dos de un directo suman cinco. */
	@Test
	void los_no_leidos_suman_la_sala_y_los_directos() {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");
		UUID sala = salaId(curso.docente(), curso.cohorte().id());
		UUID directo = directo(beta.client(), curso.alumnoId());
		mandar(curso.docente(), sala, "uno");
		mandar(curso.docente(), sala, "dos");
		mandar(curso.docente(), sala, "tres");
		mandar(beta.client(), directo, "directo uno");
		mandar(beta.client(), directo, "directo dos");
		mandar(curso.alumno(), directo, "lo mío no cuenta");

		Map<String, Object> pendiente = body(noLeidos(curso.alumno()).expectStatus().isOk());
		assertThat(pendiente).containsEntry("total", 5);
		assertThat(rooms(pendiente)).containsExactlyInAnyOrder(Map.of("roomId", sala.toString(), "unread", 3),
				Map.of("roomId", directo.toString(), "unread", 2));
		assertThat(body(salaPorId(curso.alumno(), directo).expectStatus().isOk())).containsEntry("unread", 2)
				.containsEntry("lastSeq", 3);

		// Marcar leído hasta el último de la sala deja 2; un número menor no lo sube.
		assertThat(body(leido(curso.alumno(), sala, 3).expectStatus().isOk())).containsEntry("unread", 0);
		assertThat(total(curso.alumno())).isEqualTo(2);
		leido(curso.alumno(), sala, 1).expectStatus().isOk();
		assertThat(total(curso.alumno())).isEqualTo(2);
		// Marcar el directo hasta el último lo deja en cero (aunque el último sea suyo).
		assertThat(body(leido(curso.alumno(), directo, 3).expectStatus().isOk())).containsEntry("unread", 0);
		assertThat(total(curso.alumno())).isZero();
		// El que escribió primero tiene pendiente lo que contestó el otro, y lo de la sala por separado.
		assertThat(rooms(body(noLeidos(beta.client()).expectStatus().isOk()))).containsExactlyInAnyOrder(
				Map.of("roomId", sala.toString(), "unread", 3), Map.of("roomId", directo.toString(), "unread", 1));
	}

	/** La lista de mis salas trae los directos con el otro y lo que puedo hacer en cada uno, con el último primero. */
	@Test
	void la_lista_trae_los_directos_con_el_otro_y_lo_que_puedo_hacer() {
		Curso curso = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(curso, "Beta");
		Cuenta gamma = chat.alumno(curso, "Gamma");
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID conBeta = directo(curso.alumno(), beta.id());
		UUID conGamma = directo(curso.alumno(), gamma.id());
		mandar(curso.alumno(), sala, "en la sala");
		mandar(curso.alumno(), conBeta, "a Beta");
		mandar(curso.alumno(), conGamma, "a Gamma");
		bloquear(curso.alumno(), beta.id()).expectStatus().isNoContent();

		Map<String, Object> pagina = body(salas(curso.alumno(), "").expectStatus().isOk());
		assertThat(pagina).containsEntry("totalItems", 3);
		List<Map<String, Object>> filas = items(salas(curso.alumno(), ""));
		assertThat(ids(filas)).containsExactly(conGamma, conBeta, sala);
		assertThat(filas.get(0)).containsEntry("kind", "DIRECT").containsEntry("title", "Otra Gamma")
				.containsEntry("canWrite", true).containsEntry("readOnlyReason", null);
		assertThat(peer(filas.get(0))).containsEntry("id", gamma.id().toString());
		assertThat(filas.get(1)).containsEntry("canWrite", false).containsEntry("readOnlyReason", "BLOCKED");
		assertThat(filas.get(2)).containsEntry("kind", "COHORT").containsEntry("peer", null);
		// Una página de uno: el orden y el total se mantienen.
		assertThat(ids(items(salas(curso.alumno(), "page=1&size=1")))).containsExactly(conBeta);
		assertThat(body(salas(curso.alumno(), "page=1&size=1").expectStatus().isOk())).containsEntry("totalItems", 3);
	}

	/** Criterio 19, la parte de directos: lo de otra organización no se ve ni se toca. */
	@Test
	void los_directos_y_los_bloqueos_no_cruzan_organizaciones() {
		Curso uno = Chat.curso(organizations.create());
		Curso dos = Chat.curso(organizations.create());
		Cuenta beta = chat.alumno(uno, "Beta");
		UUID directo = directo(uno.alumno(), beta.id());
		mandar(uno.alumno(), directo, "de la organización uno");
		bloquear(uno.alumno(), beta.id()).expectStatus().isNoContent();

		// La otra organización: ni la sala, ni los mensajes, ni escribir, ni abrir con una cuenta ajena, ni bloquearla.
		problema(salaPorId(dos.alumno(), directo), 404, "not-found");
		problema(mensajes(dos.alumno(), directo, ""), 404, "not-found");
		problema(enviar(dos.docente(), directo, "intruso"), 404, "not-found");
		problema(abrir(dos.alumno(), beta.id()), 404, "not-found");
		problema(abrir(dos.alumno(), uno.alumnoId()), 404, "not-found");
		problema(bloquear(dos.alumno(), beta.id()), 404, "not-found");
		assertThat(list(bloqueos(dos.alumno()).expectStatus().isOk())).isEmpty();
		assertThat(total(dos.alumno())).isZero();
		assertThat(ids(items(salas(dos.alumno(), "size=100").expectStatus().isOk()))).doesNotContain(directo);
		assertThat(list(bloqueos(uno.alumno()).expectStatus().isOk())).hasSize(1);
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> peer(Map<String, Object> sala) {
		return (Map<String, Object>) sala.get("peer");
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> rooms(Map<String, Object> pendiente) {
		return (List<Map<String, Object>>) pendiente.get("rooms");
	}
}
