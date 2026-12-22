package com.aulaquest.challenges;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import com.aulaquest.challenges.spi.ChallengeContent;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.challenges.spi.GradingStart;
import com.aulaquest.challenges.spi.OpenAttempt;
import com.aulaquest.challenges.spi.event.AttemptGraded;
import com.aulaquest.challenges.spi.event.ChallengeArchived;
import com.aulaquest.challenges.spi.event.ChallengePublished;
import com.aulaquest.challenges.spi.event.ChallengeResultChanged;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import static com.aulaquest.challenges.Desafios.BASE;
import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.archivar;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.crear;
import static com.aulaquest.challenges.Desafios.crearPedido;
import static com.aulaquest.challenges.Desafios.editar;
import static com.aulaquest.challenges.Desafios.get;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.items;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.publicar;
import static org.assertj.core.api.Assertions.assertThat;

/** La autoría de los desafíos: crear, editar, publicar y archivar, y quién puede (criterios 1 a 6 y la autoría del 24). */
@IntegrationTest
public class DesafiosIT {

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final Contenido contenido;
	private final Oyente oyente;
	private final JdbcTemplate jdbc;

	@Autowired
	DesafiosIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, Contenido contenido,
			Oyente oyente, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.contenido = contenido;
		this.oyente = oyente;
		this.jdbc = jdbc;
	}

	/** Criterio 1. */
	@Test
	void el_docente_crea_un_borrador_con_los_valores_por_defecto() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Desafios.Cohorte cohorte = Desafios.cohorteActiva(docente);

		Map<String, Object> creado = body(crearPedido(docente, cohorte.id(), Map.of("title", "  Listas  "))
				.expectStatus().isCreated());

		assertThat(creado).containsEntry("status", "DRAFT").containsEntry("kind", "THEORETICAL")
				.containsEntry("title", "Listas").containsEntry("difficulty", "MEDIUM").containsEntry("retries", 0)
				.containsEntry("approvalThreshold", 60).containsEntry("countedAttempt", "BEST")
				.containsEntry("correctionRelease", "ON_PASS").containsEntry("mandatory", false)
				.containsEntry("coins", null).containsEntry("xp", null).containsEntry("versionNumber", null);
		assertThat(items(get(docente, BASE + "/cohorts/{id}/challenges", cohorte.id()).expectStatus().isOk()))
				.extracting(item -> item.get("id")).containsExactly(creado.get("id"));
	}

	/** Criterio 2: cada límite en el borde, de los dos lados. */
	@Test
	void los_limites_de_la_configuracion_se_cumplen_en_el_borde() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Desafios.Cohorte cohorte = Desafios.cohorteActiva(docente);
		String hangul100 = "한".repeat(100);
		String pasado = Instant.now().minus(1, ChronoUnit.MINUTES).toString();

		for (Map<String, Object> malo : List.<Map<String, Object>>of(
				Map.of("title", "a".repeat(101)), Map.of("title", "한".repeat(101)), Map.of("title", "   "),
				Map.of("description", "d".repeat(20_001)), Map.of("retries", 4), Map.of("retries", -1),
				Map.of("approvalThreshold", 101), Map.of("approvalThreshold", -1), Map.of("timeLimitMinutes", 0),
				Map.of("timeLimitMinutes", 10_081), Map.of("coins", 100_001), Map.of("xp", 100_001),
				Map.of("dueAt", pasado))) {
			problema(crearPedido(docente, cohorte.id(), malo), 400, "validation-error");
		}
		Map<String, Object> bueno = new HashMap<>();
		bueno.put("title", hangul100);
		bueno.put("description", "ñ".repeat(20_000));
		bueno.put("retries", 3);
		bueno.put("approvalThreshold", 100);
		bueno.put("timeLimitMinutes", 10_080);
		bueno.put("coins", 100_000);
		bueno.put("xp", 100_000);
		bueno.put("dueAt", Instant.now().plus(1, ChronoUnit.DAYS).toString());
		Map<String, Object> creado = body(crearPedido(docente, cohorte.id(), bueno).expectStatus().isCreated());
		assertThat(creado).containsEntry("title", hangul100).containsEntry("retries", 3).containsEntry("coins", 100_000);
		assertThat(crear(docente, cohorte.id(), Map.of("timeLimitMinutes", 1, "approvalThreshold", 0))).isNotNull();

		// El techo es el PAR-13 vigente: bajado a 1, 2 ya no pasa.
		Desafios.parametro(escuela, "PAR-13", 1);
		problema(crearPedido(docente, cohorte.id(), Map.of("retries", 2)), 400, "validation-error");
		crear(docente, cohorte.id(), Map.of("retries", 1));
	}

	/** Criterios 3 y 4. */
	@Test
	void publicar_pide_el_contenido_listo_congela_la_version_1_y_despues_no_se_edita() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Desafios.Cohorte cohorte = Desafios.cohorteActiva(docente);
		UUID desafio = crear(docente, cohorte.id(), Map.of("retries", 2, "coins", 70));
		Contenido.Programa programa = contenido.programar(desafio).noListo("NO_QUESTIONS");

		Desafios.post(docente, BASE + "/challenges/{id}/publish", Map.of(), desafio).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(Desafios.PROBLEM + "content-not-ready")
				.jsonPath("$.reason").isEqualTo("NO_QUESTIONS");
		assertThat(body(get(docente, BASE + "/challenges/{id}", desafio))).containsEntry("status", "DRAFT");
		assertThat(programa.congelados()).isZero();

		editar(docente, desafio, Map.of("title", "Recursión", "retries", 1)).expectStatus().isOk();
		programa.listo();
		Map<String, Object> publicado = body(publicar(docente, desafio).expectStatus().isOk());
		assertThat(publicado).containsEntry("status", "PUBLISHED").containsEntry("versionNumber", 1)
				.containsEntry("title", "Recursión");
		assertThat(publicado.get("publishedAt")).isNotNull();
		assertThat(programa.congelados()).isEqualTo(1);
		assertThat(jdbc.queryForMap("select number, retries, coins from challenges_version where challenge_id = ?",
				desafio)).containsEntry("number", 1).containsEntry("retries", 1).containsEntry("coins", 70);

		problema(editar(docente, desafio, Map.of("title", "Otro", "retries", 0)), 409, "conflict");
		problema(publicar(docente, desafio), 409, "conflict");
		assertThat(body(get(docente, BASE + "/challenges/{id}", desafio))).containsEntry("title", "Recursión")
				.containsEntry("retries", 1).containsEntry("versionNumber", 1);
		assertThat(jdbc.queryForObject("select count(*) from challenges_version where challenge_id = ?", Integer.class,
				desafio)).isEqualTo(1);
		assertThat(oyente.publicados(desafio)).hasSize(1);
	}

	/** Criterio 5. */
	@Test
	void solo_escribe_quien_tiene_papel_de_escritura_y_el_administrador_hace_todo() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Desafios.Cohorte cohorte = Desafios.cohorteActiva(docente);
		Desafios.Cuenta lector = desafios.cuenta(escuela, Role.PROFESSOR, "Lector");
		Desafios.asignar(docente, cohorte, lector.id(), "PROFESSOR_READ_ONLY");
		Desafios.Cuenta sinPapel = desafios.cuenta(escuela, Role.PROFESSOR, "Ajeno");
		Desafios.Cuenta gestorSinPapel = desafios.cuenta(escuela, Role.GESTOR, "Gestor");
		Desafios.Cuenta gestor = desafios.cuenta(escuela, Role.GESTOR, "Gestora");
		Desafios.asignar(docente, cohorte, gestor.id(), "GESTOR");
		RestTestClient alumno = escuela.as(Role.STUDENT);
		Desafios.validado(docente, alumno, cohorte, "A-1");
		UUID desafio = crear(docente, cohorte.id(), Map.of());
		contenido.programar(desafio);

		for (RestTestClient sinPermiso : List.of(lector.client(), sinPapel.client(), gestorSinPapel.client(), alumno)) {
			problema(crearPedido(sinPermiso, cohorte.id(), Map.of()), 403, "forbidden");
			problema(editar(sinPermiso, desafio, Map.of("title", "x")), 403, "forbidden");
			problema(publicar(sinPermiso, desafio), 403, "forbidden");
			problema(archivar(sinPermiso, desafio), 403, "forbidden");
		}
		get(lector.client(), BASE + "/challenges/{id}", desafio).expectStatus().isOk();
		assertThat(items(get(lector.client(), BASE + "/cohorts/{id}/challenges", cohorte.id()))).hasSize(1);
		problema(get(sinPapel.client(), BASE + "/challenges/{id}", desafio), 403, "forbidden");
		// El alumno no ve el borrador: para él no existe.
		problema(get(alumno, BASE + "/challenges/{id}", desafio), 404, "not-found");
		assertThat(items(get(alumno, BASE + "/cohorts/{id}/challenges", cohorte.id()))).isEmpty();

		crear(gestor.client(), cohorte.id(), Map.of());
		RestTestClient admin = escuela.as(Role.ADMIN);
		UUID delAdmin = crear(admin, cohorte.id(), Map.of());
		editar(admin, desafio, Map.of("title", "Del admin")).expectStatus().isOk();
		publicar(admin, desafio).expectStatus().isOk();
		Map<String, Object> visto = body(get(alumno, BASE + "/challenges/{id}", desafio).expectStatus().isOk());
		assertThat(visto).containsEntry("freeAttemptsLeft", 1).doesNotContainKey("retries");
		archivar(admin, desafio).expectStatus().isOk();
		archivar(admin, delAdmin).expectStatus().isOk();
	}

	/** Criterio 6. */
	@Test
	void con_un_intento_abierto_no_se_archiva_y_archivado_nadie_abre() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Desafios.Cohorte cohorte = Desafios.cohorteActiva(docente);
		RestTestClient alumno = escuela.as(Role.STUDENT);
		Desafios.validado(docente, alumno, cohorte, "A-1");
		UUID desafio = crear(docente, cohorte.id(), Map.of());
		contenido.programar(desafio).notas(80);
		publicar(docente, desafio).expectStatus().isOk();
		UUID intento = id(abrir(alumno, desafio).expectStatus().isCreated());

		Desafios.post(docente, BASE + "/challenges/{id}/archive", Map.of(), desafio).expectStatus().isEqualTo(409)
				.expectBody().jsonPath("$.type").isEqualTo(Desafios.PROBLEM + "conflict")
				.jsonPath("$.reason").isEqualTo("OPEN_ATTEMPTS");
		assertThat(body(get(docente, BASE + "/challenges/{id}", desafio))).containsEntry("status", "PUBLISHED");

		Desafios.entregar(alumno, intento).expectStatus().isOk();
		Map<String, Object> archivado = body(archivar(docente, desafio).expectStatus().isOk());
		assertThat(archivado).containsEntry("status", "ARCHIVED");
		assertThat(archivado.get("archivedAt")).isNotNull();
		problema(abrir(alumno, desafio), 409, "challenge-not-open");
		problema(archivar(docente, desafio), 409, "conflict");
		assertThat(oyente.archivados(desafio)).hasSize(1);
	}

	/** Criterio 24, la parte de autoría: lo de otra organización no existe. */
	@Test
	void un_desafio_de_otra_organizacion_no_existe() {
		TestOrganization escuela = organizations.create();
		TestOrganization otra = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Desafios.Cohorte cohorte = Desafios.cohorteActiva(docente);
		UUID desafio = crear(docente, cohorte.id(), Map.of());
		contenido.programar(desafio);

		for (Role role : List.of(Role.ADMIN, Role.PROFESSOR, Role.STUDENT)) {
			problema(get(otra.as(role), BASE + "/challenges/{id}", desafio), 404, "not-found");
		}
		RestTestClient ajeno = otra.as(Role.ADMIN);
		problema(crearPedido(ajeno, cohorte.id(), Map.of()), 404, "not-found");
		problema(get(ajeno, BASE + "/cohorts/{id}/challenges", cohorte.id()), 404, "not-found");
		problema(editar(ajeno, desafio, Map.of("title", "x")), 404, "not-found");
		problema(publicar(ajeno, desafio), 404, "not-found");
		problema(archivar(ajeno, desafio), 404, "not-found");
		assertThat(body(get(docente, BASE + "/challenges/{id}", desafio))).containsEntry("status", "DRAFT");
	}

	/**
	 * El contenido de prueba: un {@link ChallengeContent} teórico, {@code @Primary}, que cada test programa
	 * por desafío (listo o no, la nota de cada intento, si la nota está al entregar o queda en corrección). Lo que
	 * nadie programó lo hace el contenido real, si hay. Va registrado en {@code ChallengesTestBeans}, como los demás
	 * beans de prueba. El de tipo práctico es {@link ContenidoPractico}, que usa uno de estos por dentro.
	 */
	public static final class Contenido implements ChallengeContent {

		private final ObjectProvider<ChallengeContent> todos;
		private final ChallengeKind tipo;
		private final ChallengeContent envoltorio;
		private final Map<UUID, Programa> programas = new ConcurrentHashMap<>();
		private final Map<UUID, UUID> desafioDelIntento = new ConcurrentHashMap<>();

		public Contenido(ObjectProvider<ChallengeContent> todos) {
			this(todos, ChallengeKind.THEORETICAL, null);
		}

		/**
		 * @param tipo el tipo de desafío que atiende
		 * @param envoltorio el bean de prueba que lo usa por dentro, que tampoco es el contenido real; o {@code null}
		 */
		Contenido(ObjectProvider<ChallengeContent> todos, ChallengeKind tipo, ChallengeContent envoltorio) {
			this.todos = todos;
			this.tipo = tipo;
			this.envoltorio = envoltorio;
		}

		/** Desde acá, ese desafío lo atiende este contenido: listo y con nota 100, salvo que se diga otra cosa. */
		public Programa programar(UUID challengeId) {
			return programas.computeIfAbsent(challengeId, id -> new Programa());
		}

		@Override
		public ChallengeKind kind() {
			return tipo;
		}

		@Override
		public Optional<String> notReadyReason(UUID challengeId) {
			Programa programa = programas.get(challengeId);
			if (programa == null) {
				return real().map(r -> r.notReadyReason(challengeId)).orElse(Optional.of("NO_CONTENT_MODULE"));
			}
			return Optional.ofNullable(programa.noListo);
		}

		@Override
		public void freeze(UUID challengeId) {
			Programa programa = programas.get(challengeId);
			if (programa == null) {
				real().orElseThrow().freeze(challengeId);
				return;
			}
			programa.congelados.incrementAndGet();
		}

		@Override
		public void prepare(OpenAttempt attempt) {
			Programa programa = programas.get(attempt.challengeId());
			if (programa == null) {
				real().orElseThrow().prepare(attempt);
				return;
			}
			desafioDelIntento.put(attempt.attemptId(), attempt.challengeId());
			programa.preparados.add(attempt);
			programa.alPreparar.run();
		}

		@Override
		public GradingStart startGrading(UUID attemptId, ClosedBy by) {
			UUID challengeId = desafioDelIntento.get(attemptId);
			if (challengeId == null) {
				return real().orElseThrow().startGrading(attemptId, by);
			}
			Programa programa = programas.get(challengeId);
			programa.arranques.add(new Programa.Arranque(attemptId, by));
			return programa.arranque;
		}

		@Override
		public BigDecimal grade(UUID attemptId) {
			UUID challengeId = desafioDelIntento.get(attemptId);
			if (challengeId == null) {
				return real().orElseThrow().grade(attemptId);
			}
			Programa programa = programas.get(challengeId);
			programa.corregidos.incrementAndGet();
			programa.alCorregir.run();
			BigDecimal nota = programa.notas.poll();
			return nota == null ? programa.notaFija : nota;
		}

		private Optional<ChallengeContent> real() {
			return todos.stream().filter(c -> c != this && c != envoltorio && c.kind() == kind()).findFirst();
		}

		/** Lo que hace el contenido de prueba con un desafío. Lo cambia el hilo del test. */
		public static final class Programa {

			private volatile String noListo;
			private volatile BigDecimal notaFija = BigDecimal.valueOf(100);
			private final Queue<BigDecimal> notas = new ConcurrentLinkedQueue<>();
			private final AtomicInteger congelados = new AtomicInteger();
			private final AtomicInteger corregidos = new AtomicInteger();
			private final List<OpenAttempt> preparados = new CopyOnWriteArrayList<>();
			private volatile Runnable alPreparar = () -> { };
			private volatile Runnable alCorregir = () -> { };
			private volatile GradingStart arranque = GradingStart.READY;
			private final List<Arranque> arranques = new CopyOnWriteArrayList<>();

			/** Una llamada a {@code startGrading}: el intento y con qué {@code closedBy} llegó. */
			public record Arranque(UUID attemptId, ClosedBy by) {
			}

			public Programa noListo(String motivo) {
				this.noListo = motivo;
				return this;
			}

			public Programa listo() {
				this.noListo = null;
				return this;
			}

			/** Las notas de los próximos intentos que se corrijan, en orden; después, la fija. */
			public Programa notas(double... notas) {
				for (double nota : notas) {
					this.notas.add(BigDecimal.valueOf(nota));
				}
				return this;
			}

			public Programa notaFija(double nota) {
				this.notaFija = BigDecimal.valueOf(nota);
				return this;
			}

			/** Corre dentro de {@code prepare}, con el resultado y el intento bloqueados: para forzar una carrera. */
			public Programa alPreparar(Runnable accion) {
				this.alPreparar = accion;
				return this;
			}

			/** Corre dentro de {@code grade}, con el resultado y el intento bloqueados: para forzar una carrera. */
			public Programa alCorregir(Runnable accion) {
				this.alCorregir = accion;
				return this;
			}

			/** Desde acá, {@code startGrading} contesta {@code PENDING}: entregar o vencer deja el intento en corrección. */
			public Programa notaPendiente() {
				this.arranque = GradingStart.PENDING;
				return this;
			}

			/** Desde acá, {@code startGrading} contesta {@code READY}, como al principio. */
			public Programa notaLista() {
				this.arranque = GradingStart.READY;
				return this;
			}

			/** Las llamadas a {@code startGrading}, en orden (también las de una transacción que se deshizo). */
			public List<Arranque> arranques() {
				return List.copyOf(arranques);
			}

			public int congelados() {
				return congelados.get();
			}

			public int corregidos() {
				return corregidos.get();
			}

			public List<OpenAttempt> preparados() {
				return List.copyOf(preparados);
			}
		}
	}

	/** Registra los eventos de {@code challenges} que llegan después del commit, como los recibiría otro módulo. */
	public static final class Oyente {

		private final List<Object> recibidos = new CopyOnWriteArrayList<>();

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, classes = {ChallengePublished.class,
				ChallengeArchived.class, AttemptGraded.class, ChallengeResultChanged.class})
		public void on(Object event) {
			recibidos.add(event);
		}

		public List<ChallengePublished> publicados(UUID challengeId) {
			return de(ChallengePublished.class).stream().filter(e -> e.challengeId().equals(challengeId)).toList();
		}

		public List<ChallengeArchived> archivados(UUID challengeId) {
			return de(ChallengeArchived.class).stream().filter(e -> e.challengeId().equals(challengeId)).toList();
		}

		public List<AttemptGraded> corregidos(UUID attemptId) {
			return de(AttemptGraded.class).stream().filter(e -> e.attemptId().equals(attemptId)).toList();
		}

		public List<ChallengeResultChanged> resultados(UUID challengeId, UUID studentId) {
			return de(ChallengeResultChanged.class).stream()
					.filter(e -> e.challengeId().equals(challengeId) && e.studentId().equals(studentId)).toList();
		}

		private <T> List<T> de(Class<T> tipo) {
			return recibidos.stream().filter(tipo::isInstance).map(tipo::cast).toList();
		}
	}
}
