package com.aulaquest.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.ai.application.SettingsService;
import com.aulaquest.ai.application.TutorService;
import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.TutorMessage;
import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.ModelPrompt;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.port.ProviderFailure;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.TutorMessages;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.challenges.ContenidoPractico;
import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.ScriptedModelProvider;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El tope de mensajes por desafío y por día se decide con la fila del usuario bloqueada: el test la toma, mete el
 * mensaje que completa el tope mientras el pedido espera, y la suelta. Antes de llamar y al guardar.
 */
@IntegrationTest
class TutorConcurrenteIT {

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
	private AttemptDirectory attempts;
	@Autowired
	private AttemptLocks locks;
	@Autowired
	private ChallengeDirectory challenges;
	@Autowired
	private CohortRoster roster;
	@Autowired
	private AccountDirectory directory;
	@Autowired
	private SettingsService settingsService;
	@Autowired
	private TutorMessages messages;
	@Autowired
	private QuotaCounters counters;
	@Autowired
	private UsageRecords usage;
	@Autowired
	private PlatformTransactionManager transactions;
	@Autowired
	private JdbcTemplate jdbc;

	private static final LocalDate DAY = LocalDate.of(2026, 12, 22);
	private final Puerta.Reloj clock = new Puerta.Reloj("2026-12-22T23:59:59Z");

	@Test
	void antes_de_llamar_espera_la_fila_y_ve_el_mensaje_que_completo_el_tope() throws Exception {
		Aula aula = aulaConTopeDeUno();
		ScriptedModelProvider provider = new ScriptedModelProvider();

		try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
			Future<String> result = whileLocked(aula, () -> thread.submit(() -> send(service(provider), aula)),
					() -> saveStudentMessage(aula, clock.instant()));

			assertThat(result.get(20, TimeUnit.SECONDS)).isEqualTo("ai-quota-exceeded");
		}
		assertThat(provider.prompts()).isEmpty();
	}

	/** Mientras el modelo responde se completa el tope: la respuesta no se guarda. */
	@Test
	void al_guardar_vuelve_a_mirar_el_tope_con_la_fila_bloqueada() throws Exception {
		Aula aula = aulaConTopeDeUno();
		CountDownLatch called = new CountDownLatch(1);
		CountDownLatch answer = new CountDownLatch(1);
		ModelProvider slow = new ScriptedModelProvider() {
			@Override
			public ModelAnswer complete(ModelPrompt prompt, Duration timeout) throws ProviderFailure {
				called.countDown();
				await(answer);
				return super.complete(prompt, timeout);
			}
		};

		try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
			Future<String> result = thread.submit(() -> send(service(slow), aula));
			await(called);
			// La llamada corre sin bloqueos: la fila del usuario se puede tomar.
			whileLocked(aula, () -> {
				answer.countDown();
				return result;
			}, () -> saveStudentMessage(aula, clock.instant()));

			assertThat(result.get(20, TimeUnit.SECONDS)).isEqualTo("ai-quota-exceeded");
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_tutor_message WHERE attempt_id = ?", Integer.class,
				aula.intento())).isEqualTo(1);
	}

	/** El día se toma después del bloqueo: quien esperó hasta mañana cuenta los mensajes de mañana. */
	@Test
	void quien_espera_la_fila_mas_alla_de_medianoche_usa_el_tope_del_dia_nuevo() throws Exception {
		Aula aula = aulaConTopeDeUno();
		saveStudentMessage(aula, clock.instant().minusSeconds(60));
		// El contador ya confirmado: el pedido espera en el FOR UPDATE y no en la creación, que vuelve a empezar.
		jdbc.update("INSERT INTO ai_quota_counter VALUES (?, ?, ?, 'USER', ?, 0, 0, 0, 0, 0, 0, now())",
				UUID.randomUUID(), aula.escuela().id(), DAY, aula.alumnaId());

		try (ExecutorService thread = Executors.newSingleThreadExecutor()) {
			Future<String> result = whileLocked(aula,
					() -> thread.submit(() -> send(service(new ScriptedModelProvider()), aula)),
					() -> clock.advance(Duration.ofSeconds(2)));

			assertThat(result.get(20, TimeUnit.SECONDS)).isEqualTo("ok");
		}
		assertThat(send(service(new ScriptedModelProvider()), aula)).isEqualTo("ai-quota-exceeded");
	}

	/** El cierre del intento no espera a la respuesta, y la respuesta ya pagada se guarda y se entrega. */
	@Test
	void si_el_intento_se_cierra_mientras_responde_se_guarda_igual() {
		Aula aula = Aula.armar(organizations, accounts, http, settings, practico);
		ModelProvider closing = new ScriptedModelProvider() {
			@Override
			public ModelAnswer complete(ModelPrompt prompt, Duration timeout) throws ProviderFailure {
				Desafios.entregar(aula.alumna(), aula.intento()).expectStatus().isOk();
				return super.complete(prompt, timeout);
			}
		};

		assertThat(send(service(closing), aula)).isEqualTo("ok");

		assertThat(jdbc.queryForObject("SELECT status FROM challenges_attempt WHERE id = ?", String.class,
				aula.intento())).isNotEqualTo("OPEN");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_tutor_message WHERE attempt_id = ?", Integer.class,
				aula.intento())).isEqualTo(2);
	}

	/** Apagar la IA frena los pedidos nuevos; el que ya salió está pago, se guarda y se entrega. */
	@Test
	void si_la_ia_se_apaga_mientras_responde_se_guarda_igual() {
		Aula aula = Aula.armar(organizations, accounts, http, settings, practico);
		ModelProvider switchingOff = new ScriptedModelProvider() {
			@Override
			public ModelAnswer complete(ModelPrompt prompt, Duration timeout) throws ProviderFailure {
				jdbc.update("UPDATE ai_org_settings SET enabled = false WHERE organization_id = ?",
						aula.escuela().id());
				return super.complete(prompt, timeout);
			}
		};

		assertThat(send(service(switchingOff), aula)).isEqualTo("ok");
		assertThat(send(service(new ScriptedModelProvider()), aula)).isEqualTo("ai-disabled");

		assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_tutor_message WHERE attempt_id = ?", Integer.class,
				aula.intento())).isEqualTo(2);
	}

	/** El {@code Retry-After} del tope del desafío es lo que falta hasta el próximo día UTC. */
	@Test
	void el_tope_del_desafio_dice_cuanto_falta_para_manana() {
		Aula aula = aulaConTopeDeUno();
		Puerta.Reloj evening = new Puerta.Reloj("2026-12-22T22:30:00Z");
		saveStudentMessage(aula, evening.instant().minusSeconds(60));
		TutorService service = service(new ScriptedModelProvider(), evening);

		assertThatThrownBy(() -> TenantScope.call(aula.escuela().id(),
				() -> service.send(aula.alumnaId(), aula.intento(), "¿Hola?")))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.properties()).containsEntry("retryAfterSeconds", 5_400L));
	}

	private Aula aulaConTopeDeUno() {
		Aula aula = Aula.armar(organizations, accounts, http, settings, practico);
		jdbc.update("UPDATE ai_org_settings SET tutor_messages_per_challenge = 1 WHERE organization_id = ?",
				aula.escuela().id());
		return aula;
	}

	private TutorService service(ModelProvider provider) {
		return service(provider, clock);
	}

	private TutorService service(ModelProvider provider, Puerta.Reloj clock) {
		return new TutorService(attempts, locks, challenges, roster, directory, settingsService,
				new Puerta(settings, counters, usage, transactions).con(provider, clock), messages, counters,
				transactions, clock);
	}

	private static String send(TutorService service, Aula aula) {
		try {
			TenantScope.call(aula.escuela().id(), () -> service.send(aula.alumnaId(), aula.intento(), "¿Hola?"));
			return "ok";
		} catch (ProblemException rejected) {
			return rejected.type().code();
		}
	}

	private void saveStudentMessage(Aula aula, Instant at) {
		TenantScope.run(aula.escuela().id(), () -> messages.save(new TutorMessage(aula.intento(), aula.desafio(),
				aula.alumnaId(), TutorMessage.Role.STUDENT, "otro mensaje", at)));
	}

	/**
	 * Toma la fila de hoy del usuario, arranca el pedido, espera a que quede trabado en la base, corre lo que pasa
	 * en el medio (en la misma transacción) y suelta.
	 */
	private Future<String> whileLocked(Aula aula, java.util.function.Supplier<Future<String>> start, Runnable meanwhile) {
		return TenantScope.call(aula.escuela().id(), () -> new TransactionTemplate(transactions).execute(status -> {
			counters.lockUser(clock.instant().atZone(ZoneOffset.UTC).toLocalDate(), aula.alumnaId(), clock.instant());
			Future<String> running = start.get();
			waitUntilBlocked();
			meanwhile.run();
			return running;
		}));
	}

	private void waitUntilBlocked() {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (jdbc.queryForObject("SELECT COUNT(*) FROM (SELECT pg_stat_clear_snapshot()) c, pg_stat_activity"
				+ " WHERE datname = current_database() AND wait_event_type = 'Lock'"
				+ " AND query ILIKE '%ai_quota_counter%'", Integer.class) < 1) {
			assertThat(Instant.now()).as("el pedido tiene que quedar esperando la fila").isBefore(deadline);
			Thread.onSpinWait();
		}
	}

	private static void await(CountDownLatch latch) {
		try {
			assertThat(latch.await(20, TimeUnit.SECONDS)).isTrue();
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			throw new AssertionError(interrupted);
		}
	}
}
