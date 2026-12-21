package com.aulaquest.chat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
 * Criterios 4 a 9: el texto del mensaje (largo y lista de caracteres, de punta a punta), el id propio, la numeración, el
 * tope de envío y la paginación. La parte pura del texto está en {@code MessageTextTest}; acá se prueba que el texto
 * pasa por ese único punto y que lo que se guarda es lo que vuelve.
 */
@IntegrationTest
class MensajesIT {

	private final TestOrganizations organizations;
	private final Chat chat;
	private final JdbcTemplate jdbc;

	@Autowired
	MensajesIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.chat = new Chat(accounts, http);
		this.jdbc = jdbc;
	}

	private record Sala(Curso curso, UUID id) {
	}

	private Sala sala() {
		Curso curso = Chat.curso(organizations.create());
		return new Sala(curso, salaId(curso.alumno(), curso.cohorte().id()));
	}

	// --- criterio 4: el largo ----------------------------------------------------------------------------------------

	@Test
	void mensajes_de_2000_caracteres_pasan_con_letras_emojis_y_hangul_y_vuelven_iguales() {
		Sala sala = sala();
		String letras = "a".repeat(2_000);
		String emojis = "😀".repeat(2_000);
		String hangul = "한".repeat(2_000);
		RestTestClient otro = chat.alumno(sala.curso(), "Otro").client();
		RestTestClient tercero = chat.alumno(sala.curso(), "Tercero").client();

		mandar(sala.curso().alumno(), sala.id(), letras);
		mandar(otro, sala.id(), emojis);
		mandar(tercero, sala.id(), hangul);

		List<Map<String, Object>> guardados = list(mensajes(sala.curso().alumno(), sala.id(), "").expectStatus().isOk());
		assertThat(guardados).extracting(m -> m.get("body")).containsExactly(letras, emojis, hangul);
	}

	@Test
	void de_2001_caracteres_vacios_o_solo_espacios_es_400_y_no_queda_nada() {
		Sala sala = sala();
		RestTestClient alumno = sala.curso().alumno();

		problema(enviar(alumno, sala.id(), "a".repeat(2_001)), 400, "validation-error");
		problema(enviar(alumno, sala.id(), "😀".repeat(2_001)), 400, "validation-error");
		problema(enviar(alumno, sala.id(), "한".repeat(2_001)), 400, "validation-error");
		problema(enviar(alumno, sala.id(), ""), 400, "validation-error");
		problema(enviar(alumno, sala.id(), "   \n  "), 400, "validation-error");
		problema(enviar(alumno, sala.id(), null), 400, "validation-error");
		problema(post(alumno, BASE + "/rooms/{id}/messages", Map.of(), sala.id()), 400, "validation-error");

		assertThat(list(mensajes(alumno, sala.id(), "").expectStatus().isOk())).isEmpty();
	}

	// --- criterio 5: la lista de caracteres --------------------------------------------------------------------------

	/** Cada forma es un caso, todas contra una sola sala: ninguna deja nada guardado. */
	@Test
	void un_caracter_fuera_de_la_lista_es_400_y_no_queda_nada() {
		Sala sala = sala();
		List<String> rechazados = List.of("con\u0000nul", "con\u0007campana", "con\ttabulador", "invertido‮atras",
				"aislado⁦x", "ancho​cero", "privado", "suelto\uD800", "suelto\uDC00z",
				"etiqueta󠁁", "linea nueva", "duro espacio", "‍", "a ‍ b");

		for (String texto : rechazados) {
			problema(enviar(sala.curso().alumno(), sala.id(), texto), 400, "validation-error");
		}

		assertThat(list(mensajes(sala.curso().alumno(), sala.id(), "").expectStatus().isOk())).isEmpty();
	}

	@Test
	void el_texto_con_formas_de_marcado_pasa_y_vuelve_igual_como_texto() {
		Sala sala = sala();
		List<String> textos = List.of("<script>alert(1)</script>", "👨‍👩‍👧", "é",
				"data:text/html,<h1>hola</h1>", "**negrita** [x](javascript:alert(1)) &lt;b&gt;", "línea 1\nlínea 2");
		for (int i = 0; i < textos.size(); i++) {
			RestTestClient cuenta = chat.alumno(sala.curso(), "Autor" + i).client();
			Map<String, Object> mensaje = body(enviar(cuenta, sala.id(), textos.get(i)).expectStatus().isCreated());
			assertThat(mensaje.get("body")).isEqualTo(textos.get(i));
		}

		List<Map<String, Object>> guardados = list(mensajes(sala.curso().docente(), sala.id(), "").expectStatus().isOk());
		assertThat(guardados).extracting(m -> m.get("body")).containsExactlyElementsOf(textos);
	}

	@Test
	void la_tilde_combinada_se_guarda_normalizada_y_los_saltos_de_linea_como_n() {
		Sala sala = sala();

		Map<String, Object> mensaje = body(enviar(sala.curso().alumno(), sala.id(), "é\r\nuno\rdos")
				.expectStatus().isCreated());

		assertThat(mensaje.get("body")).isEqualTo("é\nuno\ndos");
	}

	// --- criterio 6: el id propio -------------------------------------------------------------------------------------

	@Test
	void el_mismo_id_propio_dos_veces_deja_un_mensaje_y_la_segunda_respuesta_es_200() {
		Sala sala = sala();
		RestTestClient alumno = sala.curso().alumno();

		Map<String, Object> primero = body(enviarConId(alumno, sala.id(), "abc-1", "hola").expectStatus().isCreated());
		Map<String, Object> segundo = body(enviarConId(alumno, sala.id(), "abc-1", "hola").expectStatus().isOk());

		assertThat(segundo.get("id")).isEqualTo(primero.get("id"));
		assertThat(segundo.get("seq")).isEqualTo(primero.get("seq"));
		assertThat(list(mensajes(alumno, sala.id(), "").expectStatus().isOk())).hasSize(1);
		assertThat(body(salaPorId(alumno, sala.id()).expectStatus().isOk()).get("lastSeq")).isEqualTo(1);
	}

	@Test
	void el_mismo_id_propio_con_otro_texto_es_409_y_otro_autor_puede_usar_el_mismo_id() {
		Sala sala = sala();
		RestTestClient alumno = sala.curso().alumno();
		RestTestClient otro = chat.alumno(sala.curso(), "Otro").client();
		enviarConId(alumno, sala.id(), "ref-7", "hola").expectStatus().isCreated();

		problema(enviarConId(alumno, sala.id(), "ref-7", "otro texto"), 409, "conflict");
		enviarConId(otro, sala.id(), "ref-7", "lo mismo con otro autor").expectStatus().isCreated();

		assertThat(list(mensajes(alumno, sala.id(), "").expectStatus().isOk())).hasSize(2);
	}

	@Test
	void el_id_propio_tiene_tope_y_lista_de_caracteres() {
		Sala sala = sala();
		RestTestClient alumno = sala.curso().alumno();
		RestTestClient otro = chat.alumno(sala.curso(), "Otro").client();

		enviarConId(alumno, sala.id(), "a".repeat(80), "hola").expectStatus().isCreated();
		problema(enviarConId(otro, sala.id(), "a".repeat(81), "hola"), 400, "validation-error");
		problema(enviarConId(otro, sala.id(), "con espacio", "hola"), 400, "validation-error");
		problema(enviarConId(otro, sala.id(), "ñandú", "hola"), 400, "validation-error");
	}

	@Test
	void un_reintento_con_el_mismo_id_vuelve_aunque_la_sala_ya_sea_de_solo_lectura() {
		Sala sala = sala();
		enviarConId(sala.curso().alumno(), sala.id(), "uno", "hola").expectStatus().isCreated();
		Chat.archivar(sala.curso().docente(), sala.curso().cohorte(), sala.curso().inscripcion());

		enviarConId(sala.curso().alumno(), sala.id(), "uno", "hola").expectStatus().isOk();
		problema(enviarConId(sala.curso().alumno(), sala.id(), "dos", "hola"), 409, "chat-read-only");
	}

	// --- criterio 8: el tope de envío -----------------------------------------------------------------------------------

	@Test
	void el_mensaje_11_en_5_segundos_es_429_con_retry_after_y_no_se_guarda() {
		Sala sala = sala();
		RestTestClient alumno = sala.curso().alumno();
		for (int i = 1; i <= 10; i++) {
			assertThat(mandar(alumno, sala.id(), "mensaje " + i)).isEqualTo(i);
		}

		var respuesta = enviar(alumno, sala.id(), "el 11").expectStatus().isEqualTo(429);

		respuesta.expectHeader().exists("Retry-After");
		respuesta.expectBody().jsonPath("$.type").isEqualTo(PROBLEM + "chat-rate-limited")
				.jsonPath("$.retryAfterSeconds").isNumber();
		long espera = Long.parseLong(respuesta.returnResult(String.class).getResponseHeaders().getFirst("Retry-After"));
		assertThat(espera).isBetween(1L, 5L);
		assertThat(list(mensajes(alumno, sala.id(), "limit=100").expectStatus().isOk())).hasSize(10);
		// El tope es por cuenta: otra cuenta sigue escribiendo, y lo hace con el número que sigue.
		assertThat(mandar(sala.curso().docente(), sala.id(), "yo sí")).isEqualTo(11);
	}

	@Test
	void los_mensajes_de_hace_mas_de_5_segundos_no_cuentan_y_los_de_hace_menos_si() {
		Sala sala = sala();
		RestTestClient alumno = sala.curso().alumno();
		UUID autor = sala.curso().alumnoId();
		// Diez mensajes de la cuenta, de hace 6 segundos, desde el número 1000 (no chocan con los de la prueba).
		insertar(sala.id(), autor, 1000, 10, Instant.now().minusSeconds(6));

		assertThat(mandar(alumno, sala.id(), "pasó la ventana")).isEqualTo(1);

		insertar(sala.id(), autor, 2000, 8, Instant.now().minusSeconds(1));
		assertThat(mandar(alumno, sala.id(), "el décimo: ocho de hace 1 s y el de recién")).isEqualTo(2);
		problema(enviar(alumno, sala.id(), "el siguiente"), 429, "chat-rate-limited");
	}

	@Test
	void un_mensaje_rechazado_por_el_tope_no_consume_un_numero() {
		Sala sala = sala();
		RestTestClient alumno = sala.curso().alumno();
		insertar(sala.id(), sala.curso().alumnoId(), 1000, 10, Instant.now().minusSeconds(1));

		problema(enviar(alumno, sala.id(), "frenado"), 429, "chat-rate-limited");

		assertThat(body(salaPorId(alumno, sala.id()).expectStatus().isOk()).get("lastSeq")).isEqualTo(0);
	}

	// --- criterio 9: la paginación --------------------------------------------------------------------------------------

	@Test
	void sin_cursor_llegan_los_ultimos_50_con_before_los_anteriores_con_after_los_siguientes() {
		Sala sala = sala();
		insertar(sala.id(), UUID.randomUUID(), 1, 120, Instant.now().minusSeconds(3_600));
		jdbc.update("UPDATE chat_room SET last_seq = 120 WHERE id = ?", sala.id());
		RestTestClient alumno = sala.curso().alumno();

		List<Long> ultimos = numeros(list(mensajes(alumno, sala.id(), "").expectStatus().isOk()));
		List<Long> anteriores = numeros(list(mensajes(alumno, sala.id(), "before=71").expectStatus().isOk()));
		List<Long> siguientes = numeros(list(mensajes(alumno, sala.id(), "after=100").expectStatus().isOk()));
		List<Long> conLimite = numeros(list(mensajes(alumno, sala.id(), "after=100&limit=5").expectStatus().isOk()));
		List<Long> ultimosCinco = numeros(list(mensajes(alumno, sala.id(), "limit=5").expectStatus().isOk()));
		List<Long> haciaAtras = numeros(list(mensajes(alumno, sala.id(), "before=4&limit=100").expectStatus().isOk()));

		assertThat(ultimos).hasSize(50).startsWith(71L).endsWith(120L).isSorted();
		assertThat(anteriores).hasSize(50).startsWith(21L).endsWith(70L);
		assertThat(siguientes).hasSize(20).startsWith(101L).endsWith(120L);
		assertThat(conLimite).containsExactly(101L, 102L, 103L, 104L, 105L);
		assertThat(ultimosCinco).containsExactly(116L, 117L, 118L, 119L, 120L);
		assertThat(haciaAtras).containsExactly(1L, 2L, 3L);
		assertThat(numeros(list(mensajes(alumno, sala.id(), "after=120").expectStatus().isOk()))).isEmpty();
	}

	@Test
	void un_limite_o_un_cursor_fuera_de_rango_es_400() {
		Sala sala = sala();
		RestTestClient alumno = sala.curso().alumno();

		assertThat(list(mensajes(alumno, sala.id(), "limit=100").expectStatus().isOk())).isEmpty();
		problema(mensajes(alumno, sala.id(), "limit=101"), 400, "validation-error");
		problema(mensajes(alumno, sala.id(), "limit=0"), 400, "validation-error");
		problema(mensajes(alumno, sala.id(), "limit=-1"), 400, "validation-error");
		problema(mensajes(alumno, sala.id(), "after=1&before=5"), 400, "validation-error");
		problema(mensajes(alumno, sala.id(), "after=-1"), 400, "validation-error");
		problema(mensajes(alumno, sala.id(), "before=0"), 400, "validation-error");
		problema(mensajes(alumno, sala.id(), "after=uno"), 400, "validation-error");
		problema(mensajes(alumno, sala.id(), "limit=2.5"), 400, "validation-error");
	}

	// --- quién escribe ------------------------------------------------------------------------------------------------

	@Test
	void quien_no_es_de_la_sala_no_lee_ni_escribe() {
		Sala sala = sala();
		RestTestClient ajeno = chat.cuenta(sala.curso().escuela(), Role.STUDENT, "Ajeno").client();

		problema(mensajes(ajeno, sala.id(), ""), 403, "forbidden");
		problema(enviar(ajeno, sala.id(), "hola"), 403, "forbidden");
		problema(mensajes(sala.curso().alumno(), UUID.randomUUID(), ""), 404, "not-found");
		problema(enviar(sala.curso().alumno(), UUID.randomUUID(), "hola"), 404, "not-found");
	}

	@Test
	void el_autor_viene_con_su_nombre_y_la_hora_de_envio() {
		Sala sala = sala();
		Instant antes = Instant.now().minusSeconds(1);

		Map<String, Object> mensaje = body(enviar(sala.curso().alumno(), sala.id(), "hola").expectStatus().isCreated());

		@SuppressWarnings("unchecked")
		Map<String, Object> autor = (Map<String, Object>) mensaje.get("author");
		assertThat(autor).containsEntry("id", sala.curso().alumnoId().toString()).containsEntry("firstNames", "Usuario")
				.containsEntry("lastNames", "STUDENT");
		assertThat(mensaje).containsEntry("hidden", false).containsEntry("seq", 1);
		assertThat(Instant.parse((String) mensaje.get("sentAt"))).isAfter(antes);
	}

	/** {@code cantidad} mensajes de {@code autor} desde el número {@code desde}, todos a esa hora. */
	private void insertar(UUID sala, UUID autor, long desde, int cantidad, Instant cuando) {
		UUID organizacion = jdbc.queryForObject("SELECT organization_id FROM chat_room WHERE id = ?", UUID.class, sala);
		for (int i = 0; i < cantidad; i++) {
			jdbc.update("INSERT INTO chat_message (id, organization_id, room_id, seq, author_id, body, hidden, sent_at)"
					+ " VALUES (?, ?, ?, ?, ?, ?, false, ?)", UUID.randomUUID(), organizacion, sala, desde + i, autor,
					"mensaje " + (desde + i), java.sql.Timestamp.from(cuando.plusMillis(i)));
		}
	}
}
