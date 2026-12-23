package com.aulaquest.chat;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import io.micrometer.core.instrument.MeterRegistry;

import static com.aulaquest.chat.Chat.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Lo que queda en la base de un mensaje, y lo que pasa cuando alguien toca esa fila. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class CifradoChatIT {

	private static final String NO_DISPONIBLE = "[mensaje no disponible]";

	private final TestOrganizations organizations;
	private final Chat chat;
	private final JdbcTemplate jdbc;
	private final MeterRegistry meters;

	@Autowired
	CifradoChatIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			MeterRegistry meters) {
		this.organizations = organizations;
		this.chat = new Chat(accounts, http);
		this.jdbc = jdbc;
		this.meters = meters;
	}

	private String sellado(UUID mensaje) {
		return jdbc.queryForObject("SELECT body_sealed FROM chat_message WHERE id = ?", String.class, mensaje);
	}

	private void sellar(UUID mensaje, String valor) {
		jdbc.update("UPDATE chat_message SET body_sealed = ? WHERE id = ?", valor, mensaje);
	}

	@SuppressWarnings("unchecked")
	private static List<String> textos(RestTestClient client, UUID sala) {
		return list(mensajes(client, sala, "").expectStatus().isOk()).stream().map(fila -> (String) fila.get("body")).toList();
	}


	@Test
	void en_la_base_no_queda_el_texto_la_api_lo_devuelve_y_dos_iguales_se_guardan_distintos() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID uno = mandarId(curso.alumno(), sala, "nos vemos el jueves");
		UUID dos = mandarId(curso.alumno(), sala, "nos vemos el jueves");

		assertThat(jdbc.queryForObject("SELECT body FROM chat_message WHERE id = ?", String.class, uno)).isNull();
		assertThat(sellado(uno)).startsWith("v1:test:").doesNotContain("jueves").isNotEqualTo(sellado(dos));
		assertThat(textos(curso.docente(), sala)).containsExactly("nos vemos el jueves", "nos vemos el jueves");
	}

	@Test
	void un_valor_copiado_a_otra_fila_sala_u_organizacion_no_se_lee_y_no_rompe_la_lista() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID origen = mandarId(curso.alumno(), sala, "el original");
		UUID mismaSala = mandarId(curso.docente(), sala, "otra fila");
		UUID otraCohorte = salaId(curso.docente(), Chat.cohorteActiva(curso.docente()).id());
		UUID otraSala = mandarId(curso.docente(), otraCohorte, "otra sala");
		Curso ajeno = Chat.curso(organizations.create());
		UUID salaAjena = salaId(ajeno.alumno(), ajeno.cohorte().id());
		UUID otraOrganizacion = mandarId(ajeno.alumno(), salaAjena, "otra organización");
		String copiado = sellado(origen);

		List.of(mismaSala, otraSala, otraOrganizacion).forEach(destino -> sellar(destino, copiado));

		assertThat(textos(curso.alumno(), sala)).containsExactly("el original", NO_DISPONIBLE);
		assertThat(textos(curso.docente(), otraCohorte)).containsExactly(NO_DISPONIBLE);
		assertThat(textos(ajeno.alumno(), salaAjena)).containsExactly(NO_DISPONIBLE);
	}

	@Test
	void una_fila_movida_de_sala_o_de_autor_tampoco_se_lee() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID otra = salaId(curso.docente(), Chat.cohorteActiva(curso.docente()).id());
		UUID movido = mandarId(curso.docente(), sala, "de una sala");
		UUID atribuido = mandarId(curso.docente(), sala, "lo dije yo");

		jdbc.update("UPDATE chat_message SET room_id = ? WHERE id = ?", otra, movido);
		jdbc.update("UPDATE chat_message SET author_id = ? WHERE id = ?", curso.alumnoId(), atribuido);

		assertThat(textos(curso.docente(), otra)).containsExactly(NO_DISPONIBLE);
		assertThat(textos(curso.docente(), sala)).containsExactly(NO_DISPONIBLE);
	}

	@Test
	void una_clave_que_no_esta_se_ve_como_no_disponible_tambien_en_el_reporte_y_el_reintento_es_409() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID mensaje = id(enviarConId(curso.alumno(), sala, "propio-1", "con otra clave").expectStatus().isCreated());
		reportar(curso.docente(), mensaje, "SPAM", null).expectStatus().isCreated();
		String valor = sellado(mensaje);

		sellar(mensaje, valor.replaceFirst("v1:test:", "v1:sacada:"));

		assertThat(textos(curso.alumno(), sala)).containsExactly(NO_DISPONIBLE);
		assertThat(Chat.body(reportes(curso.docente(), curso.cohorte().id(), "").expectStatus().isOk()).toString())
				.contains(NO_DISPONIBLE).doesNotContain("sacada");
		problema(enviarConId(curso.alumno(), sala, "propio-1", "con otra clave"), 409, "conflict");
		problema(enviarConId(curso.alumno(), sala, "propio-1", NO_DISPONIBLE), 409, "conflict");
		// Con su clave vuelve, y moderarlo no tocó el valor.
		sellar(mensaje, valor);
		ocultar(curso.docente(), mensaje, "revisar").expectStatus().isOk();
		assertThat(sellado(mensaje)).isEqualTo(valor);
		assertThat(textos(curso.docente(), sala)).containsExactly("con otra clave");
	}

	@Test
	void una_lectura_con_varios_ilegibles_deja_una_sola_linea_con_el_motivo_y_la_cuenta(CapturedOutput salida) {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID sinClave = mandarId(curso.alumno(), sala, "texto secreto uno");
		UUID tocado = mandarId(curso.alumno(), sala, "texto secreto dos");
		UUID movido = mandarId(curso.alumno(), sala, "texto secreto tres");
		sellar(sinClave, sellado(sinClave).replaceFirst("v1:test:", "v1:retirada-7:"));
		String valor = sellado(tocado);
		sellar(tocado, "v1:test:" + "A".repeat(60));
		sellar(movido, valor);
		double faltaClave = fallos("missing_key");
		double noAutentico = fallos("not_authentic");

		assertThat(textos(curso.alumno(), sala)).containsExactly(NO_DISPONIBLE, NO_DISPONIBLE, NO_DISPONIBLE);

		List<String> lineas = salida.getAll().lines().filter(linea -> linea.contains(sinClave.toString())).toList();
		assertThat(lineas).singleElement().asString().contains("3 mensajes", "1 con una clave", "[retirada-7]",
				"2 que no se autentican", "0 sin cifrar", tocado.toString(), movido.toString())
				.doesNotContain("secreto", "v1:", valor.substring(8, 40));
		// Hay otros tests corriendo a la vez: la métrica sube al menos lo de este.
		assertThat(fallos("missing_key") - faltaClave).isGreaterThanOrEqualTo(1);
		assertThat(fallos("not_authentic") - noAutentico).isGreaterThanOrEqualTo(2);
	}

	private double fallos(String motivo) {
		return meters.counter("chat.encryption.decrypt.failures", "reason", motivo).count();
	}

	@Test
	void la_base_exige_una_de_las_dos_columnas_y_solo_una() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		UUID mensaje = mandarId(curso.alumno(), sala, "uno");

		assertThatThrownBy(() -> jdbc.update("UPDATE chat_message SET body = 'en claro' WHERE id = ?", mensaje))
				.isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("chat_message_text_check");
		assertThatThrownBy(() -> sellar(mensaje, null)).isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("chat_message_text_check");
	}

	/** Solo cambia la organización: sala, id, número y autor quedan como se cifraron. */
	@Test
	void un_directo_pasado_entero_a_otra_organizacion_no_se_lee_alli() {
		Curso origen = Chat.curso(organizations.create());
		UUID otro = chat.alumno(origen, "Beta").id();
		UUID sala = directo(origen.alumno(), otro);
		UUID mensaje = mandarId(origen.alumno(), sala, "entre nosotros");
		Curso destino = Chat.curso(organizations.create());
		var lector = chat.alumno(destino, "Gamma");
		// El par va ordenado como los uuid de PostgreSQL, que es el orden de su texto.
		List<UUID> par = Stream.of(destino.alumnoId(), lector.id()).sorted(Comparator.comparing(UUID::toString)).toList();

		jdbc.update("UPDATE chat_room SET organization_id = ?, account_low = ?, account_high = ? WHERE id = ?",
				destino.escuela().id(), par.get(0), par.get(1), sala);
		jdbc.update("UPDATE chat_message SET organization_id = ? WHERE id = ?", destino.escuela().id(), mensaje);

		assertThat(textos(lector.client(), sala)).containsExactly(NO_DISPONIBLE);
	}

	@Test
	void el_mensaje_mas_largo_entra_cifrado_y_lo_guardado_antes_en_claro_se_sigue_leyendo() {
		Curso curso = Chat.curso(organizations.create());
		UUID sala = salaId(curso.alumno(), curso.cohorte().id());
		String largo = "😀".repeat(2_000);
		UUID mensaje = mandarId(curso.alumno(), sala, largo);
		assertThat(sellado(mensaje)).hasSizeGreaterThan(10_000);

		jdbc.update("INSERT INTO chat_message (id, organization_id, room_id, seq, author_id, body, hidden, sent_at)"
				+ " SELECT gen_random_uuid(), organization_id, room_id, 2, author_id, 'de antes', false, sent_at"
				+ " FROM chat_message WHERE id = ?", mensaje);

		assertThat(textos(curso.alumno(), sala)).containsExactly(largo, "de antes");
	}
}
