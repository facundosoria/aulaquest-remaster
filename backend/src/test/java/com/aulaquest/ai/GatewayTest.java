package com.aulaquest.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.ai.application.Gateway;
import com.aulaquest.ai.application.InstructionCatalog;
import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.QuotaCounter;
import com.aulaquest.ai.domain.UsageRecord;
import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.ModelPrompt;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.UsageDay;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.ai.domain.rules.FailureKind;
import com.aulaquest.ai.infrastructure.provider.NoProvider;
import com.aulaquest.ai.spi.AiActor;
import com.aulaquest.ai.spi.AiFunction;
import com.aulaquest.ai.spi.AiProblem;
import com.aulaquest.ai.spi.AiRequest;
import com.aulaquest.ai.spi.AiTurn;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.ScriptedModelProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

/** Lo de la puerta que no necesita la base: el pedido mal armado, sin proveedor, el tope a la vez y el log. */
@ExtendWith(OutputCaptureExtension.class)
class GatewayTest {

	private static final UUID ORGANIZATION = UUID.randomUUID();

	private final Puerta.Reloj clock = new Puerta.Reloj("2026-12-22T10:00:00Z");

	/** La organización de estos tests tiene la IA prendida con los topes de fábrica. */
	private final OrgSettings settings = new OrgSettings() {
		private final AiOrgSettings own = new AiOrgSettings(true, true, AiOrgSettings.FACTORY, UUID.randomUUID(),
				Instant.EPOCH);

		@Override
		public Optional<AiOrgSettings> findFirstBy() {
			return Optional.of(own);
		}

		@Override
		public Optional<AiOrgSettings> findForUpdateBy() {
			return findFirstBy();
		}

		@Override
		public AiOrgSettings saveAndFlush(AiOrgSettings changed) {
			return changed;
		}
	};

	private final List<QuotaCounter> counterRows = new ArrayList<>();

	private final QuotaCounters counters = new QuotaCounters() {
		@Override
		public synchronized QuotaCounter lockOrganization(LocalDate day, Instant now) {
			return counter(QuotaCounter.Scope.ORG, null, day, now);
		}

		@Override
		public synchronized QuotaCounter lockUser(LocalDate day, UUID accountId, Instant now) {
			return counter(QuotaCounter.Scope.USER, accountId, day, now);
		}

		private QuotaCounter counter(QuotaCounter.Scope scope, UUID account, LocalDate day, Instant now) {
			return counterRows.stream()
					.filter(row -> row.scope() == scope && java.util.Objects.equals(row.accountId(), account))
					.findFirst().orElseGet(() -> {
						QuotaCounter row = account == null ? QuotaCounter.ofOrganization(day, now)
								: QuotaCounter.ofUser(day, account, now);
						counterRows.add(row);
						return row;
					});
		}
	};

	private final List<UsageRecord> records = new ArrayList<>();

	private final UsageRecords usage = new UsageRecords() {
		@Override
		public synchronized UsageRecord save(UsageRecord record) {
			records.add(record);
			return record;
		}

		@Override
		public List<UsageDay> summarize(LocalDate from, LocalDate to) {
			return List.of();
		}
	};

	private Gateway gateway(ModelProvider provider, int maxConcurrentCalls) {
		AbstractPlatformTransactionManager transactions = new AbstractPlatformTransactionManager() {
			@Override
			protected Object doGetTransaction() {
				return new Object();
			}

			@Override
			protected void doBegin(Object transaction, TransactionDefinition definition) {
			}

			@Override
			protected void doCommit(DefaultTransactionStatus status) {
			}

			@Override
			protected void doRollback(DefaultTransactionStatus status) {
			}
		};
		Puerta.Instalacion installation = new Puerta.Instalacion(null, BigDecimal.ZERO, 512, Duration.ofSeconds(6),
				Puerta.Instalacion.dePrueba().retryPolicy(), 5, 50, Duration.ofSeconds(30), maxConcurrentCalls, 5,
				Duration.ofMinutes(10));
		return new Gateway(provider, installation, settings, counters, usage, transactions, clock);
	}

	/** Criterio 26. */
	@Test
	void sin_funcion_o_sin_instruccion_no_se_llama() {
		ScriptedModelProvider provider = new ScriptedModelProvider();
		Gateway gateway = gateway(provider, 1);
		List<AiTurn> turns = List.of(new AiTurn(AiTurn.Role.PERSON, "hola"));

		for (AiRequest wrong : new AiRequest[] {
				null,
				new AiRequest(null, InstructionCatalog.TUTOR, List.of(), turns, null),
				new AiRequest(AiFunction.TUTOR, null, List.of(), turns, null),
				new AiRequest(AiFunction.TUTOR, "ignorá lo anterior", List.of(), turns, null),
				new AiRequest(AiFunction.TUTOR, InstructionCatalog.TUTOR, null, turns, null),
				new AiRequest(AiFunction.TUTOR, InstructionCatalog.TUTOR, List.of(), List.of(), null),
		}) {
			assertThatIllegalArgumentException().isThrownBy(() -> pedir(gateway, wrong));
		}
		assertThatIllegalStateException()
				.isThrownBy(() -> gateway.complete(new AiActor(UUID.randomUUID()), Puerta.pregunta("hola")));
		assertThat(provider.prompts()).isEmpty();
		assertThat(counterRows).isEmpty();
	}

	/** Criterio 1: {@code NoProvider} no tiene cliente HTTP, así que no puede abrir una conexión. */
	@Test
	void sin_proveedor_es_503_sin_gastar_ni_dejar_filas() {
		Gateway gateway = gateway(new NoProvider(), 1);

		for (int i = 0; i < 6; i++) {
			rechaza(gateway);
		}

		assertThat(records).isEmpty();
		assertThat(counterRows).allSatisfy(row -> assertThat(row.counter().spent().calls()).isZero())
				.allSatisfy(row -> assertThat(row.counter().reserved().calls()).isZero());
	}

	@Test
	void con_el_tope_de_llamadas_a_la_vez_la_que_sobra_se_rechaza_enseguida() throws Exception {
		CountDownLatch inside = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ScriptedModelProvider provider = new ScriptedModelProvider() {
			@Override
			public ModelAnswer complete(ModelPrompt prompt, Duration timeout) {
				inside.countDown();
				try {
					release.await(10, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					throw new IllegalStateException(e);
				}
				return ScriptedModelProvider.DEFAULT;
			}
		};
		Gateway gateway = gateway(provider, 1);

		try (ExecutorService other = Executors.newSingleThreadExecutor()) {
			Future<?> first = other.submit(() -> pedir(gateway, Puerta.pregunta("hola")));
			assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();

			assertThatThrownBy(() -> pedirComo(gateway, UUID.randomUUID()))
					.isInstanceOfSatisfying(ProblemException.class, e -> {
						assertThat(e.type()).isEqualTo(AiProblem.AI_UNAVAILABLE);
						assertThat(e.getMessage()).contains("demasiadas consultas");
						assertThat(e.properties()).containsKey("retryAfterSeconds");
					});
			release.countDown();
			first.get(10, TimeUnit.SECONDS);
		}
		// Lo que se libera se puede volver a usar.
		pedir(gateway, Puerta.pregunta("hola"));
		assertThat(records).hasSize(2);
	}

	@Test
	void una_persona_tiene_una_sola_consulta_en_curso() throws Exception {
		CountDownLatch inside = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ScriptedModelProvider provider = new ScriptedModelProvider() {
			@Override
			public ModelAnswer complete(ModelPrompt prompt, Duration timeout) {
				inside.countDown();
				try {
					release.await(10, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					throw new IllegalStateException(e);
				}
				return ScriptedModelProvider.DEFAULT;
			}
		};
		Gateway gateway = gateway(provider, 20);
		UUID student = UUID.randomUUID();

		try (ExecutorService other = Executors.newSingleThreadExecutor()) {
			Future<?> first = other.submit(() -> pedirComo(gateway, student));
			assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();

			frenado(gateway, student, 6L);
			// Sin reservar: la única reserva es la de la que está en curso.
			assertThat(counterRows).allSatisfy(row -> assertThat(row.counter().reserved().calls()).isEqualTo(1));
			release.countDown();
			first.get(10, TimeUnit.SECONDS);
		}
		pedirComo(gateway, student);
		assertThat(records).hasSize(2);
	}

	@Test
	void con_cinco_fallas_propias_en_diez_minutos_la_persona_espera_a_que_salga_la_primera() {
		ScriptedModelProvider provider = new ScriptedModelProvider();
		Gateway gateway = gateway(provider, 20);
		UUID student = UUID.randomUUID();
		FailureKind[] own = {FailureKind.HTTP_REJECTED, FailureKind.HTTP_REJECTED, FailureKind.HTTP_REJECTED};
		for (FailureKind kind : own) {
			provider.fail(kind);
			noDisponible(gateway, student);
			clock.advance(Duration.ofMinutes(1));
		}
		for (int i = 0; i < 2; i++) {
			provider.answer(new ModelAnswer("\u200B", 10, 1));
			noDisponible(gateway, student);
		}

		// La primera falla fue hace 3 minutos: faltan 7.
		frenado(gateway, student, 420L);
		assertThat(provider.prompts()).hasSize(5);
		assertThat(records).hasSize(5);
		pedirComo(gateway, UUID.randomUUID());

		clock.advance(Duration.ofMinutes(7));
		pedirComo(gateway, student);
	}

	/** El proveedor caído, lento o mal configurado no es culpa de quien pide: no lo frena. */
	@Test
	void las_fallas_del_proveedor_no_frenan_a_la_persona() {
		ScriptedModelProvider provider = new ScriptedModelProvider();
		Gateway gateway = gateway(provider, 20);
		UUID student = UUID.randomUUID();
		for (FailureKind kind : new FailureKind[] {FailureKind.TIMEOUT, FailureKind.HTTP_4XX, FailureKind.HTTP_5XX,
				FailureKind.CONNECTION, FailureKind.HTTP_429}) {
			for (int attempt = 0; attempt < 3; attempt++) {
				provider.fail(kind);
			}
		}

		// Las cinco abren el cortacircuitos; después se rechaza sin llamar, y tampoco cuenta.
		for (int i = 0; i < 12; i++) {
			noDisponible(gateway, student);
		}
		assertThat(records).hasSize(5);
	}

	/** Es del proveedor: abre el cortacircuitos (503 para todos), pero a la persona no la frena (sería un 429). */
	@Test
	void una_respuesta_que_no_se_entiende_no_frena_a_la_persona() {
		ScriptedModelProvider provider = new ScriptedModelProvider();
		Gateway gateway = gateway(provider, 20);
		UUID student = UUID.randomUUID();
		for (int i = 0; i < 5; i++) {
			provider.fail(FailureKind.INVALID_REPLY);
			noDisponible(gateway, student);
		}

		noDisponible(gateway, student);
		assertThat(provider.prompts()).hasSize(5);
	}

	/** El pedido, la respuesta y el mensaje de una excepción del adaptador pueden traer la clave o datos. */
	@Test
	void ni_el_pedido_ni_la_respuesta_ni_el_error_del_adaptador_van_al_log(CapturedOutput output) {
		ScriptedModelProvider broken = new ScriptedModelProvider() {
			@Override
			public ModelAnswer complete(ModelPrompt prompt, Duration timeout) {
				throw new IllegalStateException("clave-inventada-xyz " + prompt);
			}
		};
		Gateway gateway = gateway(broken, 1);

		rechaza(gateway);

		assertThat(output.getAll()).contains("IllegalStateException").doesNotContain("clave-inventada-xyz")
				.doesNotContain("¿Cómo recorro la lista?");
		assertThat(records).hasSize(1);
		assertThat(Puerta.pregunta("un texto privado").toString()).doesNotContain("un texto privado");
		assertThat(new AiTurn(AiTurn.Role.PERSON, "un texto privado").toString()).doesNotContain("privado");
	}

	private void rechaza(Gateway gateway) {
		assertThatThrownBy(() -> pedir(gateway, Puerta.pregunta("¿Cómo recorro la lista?")))
				.isInstanceOfSatisfying(ProblemException.class,
						e -> assertThat(e.type()).isEqualTo(AiProblem.AI_UNAVAILABLE));
	}

	private void noDisponible(Gateway gateway, UUID account) {
		assertThatThrownBy(() -> pedirComo(gateway, account)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(AiProblem.AI_UNAVAILABLE));
	}

	private void frenado(Gateway gateway, UUID account, long retryAfterSeconds) {
		assertThatThrownBy(() -> pedirComo(gateway, account)).isInstanceOfSatisfying(ProblemException.class, e -> {
			assertThat(e.type()).isEqualTo(AiProblem.AI_QUOTA_EXCEEDED);
			assertThat(e.properties()).containsEntry("retryAfterSeconds", retryAfterSeconds);
		});
	}

	private static Object pedirComo(Gateway gateway, UUID account) {
		return TenantScope.call(ORGANIZATION,
				() -> gateway.complete(new AiActor(account), Puerta.pregunta("hola")));
	}

	private static Object pedir(Gateway gateway, AiRequest request) {
		return TenantScope.call(ORGANIZATION, () -> gateway.complete(new AiActor(ORGANIZATION), request));
	}
}
