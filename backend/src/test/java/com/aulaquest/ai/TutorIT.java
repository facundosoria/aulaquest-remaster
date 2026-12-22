package com.aulaquest.ai;

import static com.aulaquest.ai.Aula.escribir;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.items;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.ai.application.SettingsService;
import com.aulaquest.ai.application.TutorService;
import com.aulaquest.ai.domain.TutorMessage;
import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.ModelPrompt;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.TutorMessages;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.ai.domain.rules.FailureKind;
import com.aulaquest.ai.domain.rules.PromptMessage;
import com.aulaquest.ai.spi.AiProblem;
import com.aulaquest.challenges.ContenidoPractico;
import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.ScriptedModelProvider;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;

/** El tutor de un intento práctico por su API: criterios 5, 6, 12 y 16 a 21. */
@IntegrationTest
class TutorIT {

	@Autowired
	private TestOrganizations organizations;
	@Autowired
	private AccountService accounts;
	@Autowired
	private RestTestClient http;
	@Autowired
	private OrgSettings settings;
	@Autowired
	private ContenidoPractico practico;
	@Autowired
	private DesafiosIT.Contenido teorico;
	@Autowired
	private ScriptedModelProvider provider;
	@Autowired
	private TutorMessages messages;
	@Autowired
	private JdbcTemplate jdbc;

	@BeforeEach
	void reset() {
		provider.reset();
	}

	private Aula aula() {
		return Aula.armar(organizations, accounts, http, settings, practico);
	}

	@Test
	void responde_guarda_los_dos_turnos_y_dice_cuanto_queda() {
		Aula aula = aula();

		Map<String, Object> first = body(escribir(aula.alumna(), aula.intento(), "¿Cómo empiezo?").expectStatus().isOk());

		assertThat(first).containsEntry("truncated", false).containsEntry("remainingToday", 59)
				.containsEntry("remainingInChallenge", 14);
		assertThat(map(first.get("studentMessage"))).containsEntry("role", "STUDENT")
				.containsEntry("text", "¿Cómo empiezo?");
		assertThat(map(first.get("reply"))).containsEntry("role", "TUTOR")
				.containsEntry("text", "Respuesta de prueba.");
		assertThat(jdbc.queryForList("SELECT role FROM ai_tutor_message WHERE attempt_id = ? ORDER BY role",
				String.class, aula.intento())).containsExactly("STUDENT", "TUTOR");
		assertThat(jdbc.queryForList("SELECT outcome || ' ' || input_tokens || ' ' || output_tokens FROM ai_usage"
				+ " WHERE organization_id = ?", String.class, aula.escuela().id())).containsExactly("OK 10 5");
		assertThat(body(escribir(aula.alumna(), aula.intento(), "¿Y después?").expectStatus().isOk()))
				.containsEntry("remainingToday", 58).containsEntry("remainingInChallenge", 13);
	}

	@Test
	void al_proveedor_no_llega_ningun_dato_de_quien_escribe() {
		Aula aula = aula();
		String message = "Soy ZULEMA, de apellido alvarez, legajo leg-48213x, mi correo " + aula.correo().toUpperCase()
				+ ", el de otra persona compa@aulaquest.test, el id 123e4567-e89b-12d3-a456-426614174000,"
				+ " el número 4012345678 y el 1234567.";

		escribir(aula.alumna(), aula.intento(), message).expectStatus().isOk();
		escribir(aula.alumna(), aula.intento(), "¿Seguimos?").expectStatus().isOk();

		String clean = "Soy [nombre], de apellido [apellido], legajo [legajo], mi correo [correo], el de otra persona [correo],"
				+ " el id [identificador], el número [número] y el 1234567.";
		assertThat(provider.prompts().getFirst().messages()).extracting(PromptMessage::text).containsExactly(clean);
		// En el segundo pedido, lo guardado sale saneado otra vez.
		assertThat(provider.prompts().getLast().messages().getFirst().text()).isEqualTo(clean);
		for (ModelPrompt prompt : provider.prompts()) {
			assertThat(prompt.toString() + prompt.instruction() + prompt.messages().stream().map(PromptMessage::text)
					.toList()).doesNotContainIgnoringCase("zulema").doesNotContainIgnoringCase("lvarez")
					.doesNotContainIgnoringCase(Aula.LEGAJO).doesNotContainIgnoringCase(aula.correo())
					.doesNotContain(aula.alumnaId().toString()).doesNotContain(aula.escuela().id().toString())
					.doesNotContain(aula.curso().cohorte().id().toString()).doesNotContain(aula.intento().toString());
		}
		// Lo que se guarda es lo que escribió.
		assertThat(jdbc.queryForList("SELECT text FROM ai_tutor_message WHERE attempt_id = ? AND role = 'STUDENT'",
				String.class, aula.intento())).contains(message);
	}

	@Test
	void van_la_instruccion_el_titulo_y_los_ultimos_seis_turnos() {
		Aula aula = aula();
		Instant start = Instant.now().minus(1, ChronoUnit.HOURS);
		TenantScope.run(aula.escuela().id(), () -> {
			for (int turn = 0; turn < 10; turn++) {
				// De a pares a la misma hora, como se guardan.
				messages.save(new TutorMessage(aula.intento(), aula.desafio(), aula.alumnaId(),
						turn % 2 == 0 ? TutorMessage.Role.STUDENT : TutorMessage.Role.TUTOR, "turno " + turn,
						start.plusSeconds(turn / 2)));
			}
		});

		escribir(aula.alumna(), aula.intento(), "ahora").expectStatus().isOk();

		ModelPrompt prompt = provider.prompts().getFirst();
		assertThat(prompt.instruction()).startsWith("Sos el tutor").contains(Aula.TITULO);
		assertThat(prompt.messages()).extracting(PromptMessage::text)
				.containsExactly("turno 4", "turno 5", "turno 6", "turno 7", "turno 8", "turno 9", "ahora");
		assertThat(prompt.messages()).extracting(m -> m.role().name())
				.containsExactly("PERSON", "MODEL", "PERSON", "MODEL", "PERSON", "MODEL", "PERSON");
	}

	@Test
	void la_respuesta_es_texto_limpio_dentro_de_un_json() {
		Aula aula = aula();
		String html = "<script>alert(1)</script> <img src=x onerror=alert(1)> [x](javascript:alert(1))";
		provider.answer(new ModelAnswer(html, 10, 5));
		provider.answer(new ModelAnswer("a\u202Eb\u200Bc\u0000d\u0007", 10, 5));
		provider.answer(new ModelAnswer("x".repeat(8_001), 10, 5));
		provider.answer(new ModelAnswer("\u200B\u0000", 10, 5));

		Map<String, Object> first = body(escribir(aula.alumna(), aula.intento(), "uno").expectStatus().isOk()
				.expectHeader().contentType(MediaType.APPLICATION_JSON)
				.expectHeader().valueEquals("X-Content-Type-Options", "nosniff"));
		assertThat(map(first.get("reply"))).containsEntry("text", html);
		Map<String, Object> second = body(escribir(aula.alumna(), aula.intento(), "dos").expectStatus().isOk());
		assertThat(map(second.get("reply"))).containsEntry("text", "abcd");
		Map<String, Object> third = body(escribir(aula.alumna(), aula.intento(), "tres").expectStatus().isOk());
		assertThat(third).containsEntry("truncated", true);
		assertThat((String) map(third.get("reply")).get("text")).hasSize(8_000);
		problema(escribir(aula.alumna(), aula.intento(), "cuatro"), 503, "ai-unavailable");
		assertThat(turns(aula)).isEqualTo(6);
	}

	@Test
	void si_el_proveedor_falla_no_se_guarda_nada_ni_se_gasta_el_cupo(@Autowired AttemptDirectory attempts,
			@Autowired AttemptLocks locks, @Autowired ChallengeDirectory challenges, @Autowired CohortRoster roster,
			@Autowired AccountDirectory directory, @Autowired SettingsService settingsService,
			@Autowired QuotaCounters counters, @Autowired UsageRecords usage,
			@Autowired PlatformTransactionManager transactions) {
		Aula aula = aula();
		// Con una puerta propia: las fallas no le tocan el cortacircuitos a la del contexto.
		ScriptedModelProvider failing = new ScriptedModelProvider();
		failing.fail(FailureKind.TIMEOUT);
		Puerta.Reloj clock = new Puerta.Reloj(Instant.now().toString());
		TutorService own = new TutorService(attempts, locks, challenges, roster, directory, settingsService,
				new Puerta(settings, counters, usage, transactions).con(failing, clock), messages, counters,
				transactions, clock);

		assertThatThrownBy(() -> TenantScope.call(aula.escuela().id(),
				() -> own.send(aula.alumnaId(), aula.intento(), "¿Hola?")))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(AiProblem.AI_UNAVAILABLE));

		assertThat(turns(aula)).isZero();
		assertThat(jdbc.queryForObject("SELECT calls + reserved_calls FROM ai_quota_counter"
				+ " WHERE organization_id = ? AND scope = 'USER'", Integer.class, aula.escuela().id())).isZero();
		assertThat(jdbc.queryForList("SELECT outcome FROM ai_usage WHERE organization_id = ?", String.class,
				aula.escuela().id())).containsExactly("FAILED");
	}

	@Test
	void un_intento_teorico_cerrado_vencido_o_en_correccion_no_tiene_tutor() {
		Aula closed = aula();
		entregar(closed.alumna(), closed.intento()).expectStatus().isOk();
		problema(escribir(closed.alumna(), closed.intento(), "hola"), 409, "tutor-not-available");

		Aula pending = aula();
		practico.programar(pending.desafio()).notaPendiente();
		entregar(pending.alumna(), pending.intento()).expectStatus().isOk();
		problema(escribir(pending.alumna(), pending.intento(), "hola"), 409, "tutor-not-available");

		// Vencido y todavía sin cerrar: la tarea pasa una vez por minuto.
		Aula expired = aula();
		jdbc.update("UPDATE challenges_attempt SET expires_at = now() - interval '1 second' WHERE id = ?",
				expired.intento());
		problema(escribir(expired.alumna(), expired.intento(), "hola"), 409, "tutor-not-available");

		Aula theory = aula();
		UUID challenge = publicado(theory.curso(), teorico, Map.of(), 80);
		UUID attempt = id(abrir(theory.alumna(), challenge).expectStatus().isCreated());
		problema(escribir(theory.alumna(), attempt, "hola"), 409, "tutor-not-available");

		assertThat(provider.prompts()).isEmpty();
	}

	@Test
	void solo_el_alumno_dueno_que_cursa() {
		Aula aula = aula();
		escribir(aula.alumna(), aula.intento(), "hola").expectStatus().isOk();
		Aula elsewhere = aula();
		provider.reset();

		// Otro alumno de la misma escuela, otra escuela, y un intento que no existe: 404.
		RestTestClient other = aula.escuela().as(Role.STUDENT);
		for (RestTestClient client : List.of(other, elsewhere.alumna())) {
			problema(escribir(client, aula.intento(), "hola"), 404, "not-found");
			problema(get(client, Aula.URL, aula.intento()), 404, "not-found");
		}
		problema(escribir(aula.alumna(), UUID.randomUUID(), "hola"), 404, "not-found");
		for (Role role : new Role[] {Role.PROFESSOR, Role.ADMIN, Role.GESTOR}) {
			problema(escribir(aula.escuela().as(role), aula.intento(), "hola"), 403, "forbidden");
			problema(get(aula.escuela().as(role), Aula.URL, aula.intento()), 403, "forbidden");
		}

		Desafios.retirar(aula.curso().docente(), aula.inscripcion());
		problema(escribir(aula.alumna(), aula.intento(), "hola"), 403, "forbidden");
		assertThat(provider.prompts()).isEmpty();
		// Lo que ya habló sigue siendo suyo.
		assertThat(items(get(aula.alumna(), Aula.URL, aula.intento()).expectStatus().isOk())).hasSize(2);
	}

	@Test
	void el_mensaje_va_de_1_a_2000_caracteres_de_texto() {
		Aula aula = aula();

		for (String message : List.of("", "   \n", "가".repeat(2_001), "\u00A0\u00A0", "\u2007\u202F", "\u200B",
				"\u0001\u3164\u0301")) {
			problema(escribir(aula.alumna(), aula.intento(), message), 400, "validation-error");
		}
		// Un sustituto suelto y un cuerpo sin mensaje.
		for (String json : List.of("{\"message\":\"a\\ud800\"}", "{}")) {
			problema(aula.alumna().post().uri(Aula.URL, aula.intento()).contentType(MediaType.APPLICATION_JSON)
					.body(json).exchange(), 400, "validation-error");
		}
		assertThat(provider.prompts()).isEmpty();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_quota_counter WHERE organization_id = ?",
				Integer.class, aula.escuela().id())).isZero();

		for (String message : List.of("😀", "я", "漢", "?", "\u00A0a\u200B")) {
			escribir(aula.alumna(), aula.intento(), message).expectStatus().isOk();
		}
		escribir(aula.alumna(), aula.intento(), "가".repeat(2_000)).expectStatus().isOk();
		escribir(aula.alumna(), aula.intento(), "😀".repeat(2_000)).expectStatus().isOk();
		assertThat(jdbc.queryForList("SELECT char_length(text) FROM ai_tutor_message WHERE attempt_id = ?"
				+ " AND role = 'STUDENT'", Integer.class, aula.intento()))
				.filteredOn(length -> length == 2_000).hasSize(2);
	}

	@Test
	void la_conversacion_va_del_mas_viejo_al_mas_nuevo_y_paginada() {
		Aula aula = aula();
		for (String message : List.of("uno", "dos", "tres")) {
			escribir(aula.alumna(), aula.intento(), message).expectStatus().isOk();
		}
		entregar(aula.alumna(), aula.intento()).expectStatus().isOk();

		List<Object> texts = new ArrayList<>();
		for (int page = 0; page < 2; page++) {
			Map<String, Object> body = body(get(aula.alumna(), Aula.URL + "?page={page}&size=4", aula.intento(), page)
					.expectStatus().isOk());
			assertThat(body).containsEntry("totalItems", 6).containsEntry("size", 4);
			for (Object item : (List<?>) body.get("items")) {
				texts.add(map(item).get("role") + " " + map(item).get("text"));
			}
		}

		assertThat(texts).containsExactly("STUDENT uno", "TUTOR Respuesta de prueba.", "STUDENT dos",
				"TUTOR Respuesta de prueba.", "STUDENT tres", "TUTOR Respuesta de prueba.");
		get(aula.alumna(), Aula.URL + "?size=100", aula.intento()).expectStatus().isOk();
		problema(get(aula.alumna(), Aula.URL + "?size=101", aula.intento()), 400, "validation-error");
	}

	@Test
	void el_tope_del_desafio_cuenta_por_alumno_en_todos_sus_intentos() {
		Aula aula = aula();
		jdbc.update("UPDATE ai_org_settings SET tutor_messages_per_challenge = 2 WHERE organization_id = ?",
				aula.escuela().id());
		TenantScope.run(aula.escuela().id(), () -> {
			// Otro alumno del mismo desafío no le gasta el tope; otro intento propio, sí.
			UUID other = UUID.randomUUID();
			for (int sent = 0; sent < 2; sent++) {
				messages.save(new TutorMessage(UUID.randomUUID(), aula.desafio(), other, TutorMessage.Role.STUDENT,
						"de otro", Instant.now()));
			}
			messages.save(new TutorMessage(UUID.randomUUID(), aula.desafio(), aula.alumnaId(),
					TutorMessage.Role.STUDENT, "de otro intento", Instant.now()));
		});

		assertThat(body(escribir(aula.alumna(), aula.intento(), "el segundo").expectStatus().isOk()))
				.containsEntry("remainingInChallenge", 0);
		problema(escribir(aula.alumna(), aula.intento(), "el tercero"), 429, "ai-quota-exceeded");
	}

	@Test
	void con_la_ia_o_el_tutor_apagados_se_lee_pero_no_se_escribe() {
		for (String column : List.of("enabled", "tutor_enabled")) {
			Aula aula = aula();
			escribir(aula.alumna(), aula.intento(), "antes").expectStatus().isOk();
			jdbc.update("UPDATE ai_org_settings SET " + column + " = false WHERE organization_id = ?",
					aula.escuela().id());

			problema(escribir(aula.alumna(), aula.intento(), "después"), 403, "ai-disabled");
			assertThat(items(get(aula.alumna(), Aula.URL, aula.intento()).expectStatus().isOk())).hasSize(2);
		}
	}

	private int turns(Aula aula) {
		return jdbc.queryForObject("SELECT count(*) FROM ai_tutor_message WHERE attempt_id = ?", Integer.class,
				aula.intento());
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> map(Object value) {
		return (Map<String, Object>) value;
	}
}
