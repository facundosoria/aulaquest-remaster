package com.aulaquest.roadmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.economy.spi.EconomyLedger;
import com.aulaquest.economy.spi.LivesPurchase;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static com.aulaquest.roadmap.Camino.crearNodo;
import static com.aulaquest.roadmap.Camino.mio;
import static com.aulaquest.roadmap.Camino.nodos;
import static com.aulaquest.roadmap.Camino.seccion;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Los nodos de recuperación, por la API de {@code challenges} y con {@code economy} de verdad (criterios 21 a 25). Cada
 * alumno empieza con una vida (máximo 3, {@code PAR-12}) y la pierde en un desafío que desaprueba dos veces: el primer
 * intento es gratis y el segundo pone la vida en juego.
 */
@IntegrationTest
class RecuperacionIT {

	private static final ParameterizedTypeReference<Map<String, Object>> MAPA = new ParameterizedTypeReference<>() { };

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final EconomyLedger ledger;
	private final TransactionTemplate transaction;
	private final JdbcTemplate jdbc;

	@Autowired
	RecuperacionIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, EconomyLedger ledger,
			PlatformTransactionManager transactions, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.ledger = ledger;
		this.transaction = new TransactionTemplate(transactions);
		this.jdbc = jdbc;
	}

	/** Criterio 21: con una vida, también en juego, no se abre; con cero, se abre sin poner vida en juego. */
	@Test
	void solo_se_abre_con_cero_vidas_contando_la_que_esta_en_juego() {
		Escenario e = escenario();
		problemaDeVidas(e);
		Map<String, Object> enVista = nodos(body(mio(e.curso().alumno(), e.cohorte()).expectStatus().isOk()))
				.get(e.nodo().toString());
		assertThat(enVista).containsEntry("state", "LOCKED").containsEntry("livesPolicy", "RECOVERY");
		assertThat(enVista.get("missing")).isEqualTo(Map.of("nodes", List.of(), "sections", List.of(), "xp", 0,
				"reason", "LIVES_AVAILABLE"));

		intentar(e.curso().alumno(), e.pierde());
		UUID enJuego = id(abrir(e.curso().alumno(), e.pierde()).expectStatus().isCreated());
		assertThat(vidas(e)).containsEntry("lives", 1).containsEntry("reserved_lives", 1);
		problemaDeVidas(e);

		entregar(e.curso().alumno(), enJuego).expectStatus().isOk();
		assertThat(vidas(e)).containsEntry("lives", 0).containsEntry("reserved_lives", 0);
		assertThat(nodos(body(mio(e.curso().alumno(), e.cohorte()).expectStatus().isOk())).get(e.nodo().toString()))
				.containsEntry("state", "AVAILABLE");
		assertThat(body(abrir(e.curso().alumno(), e.recuperacion()).expectStatus().isCreated()))
				.containsEntry("lifeAtStake", false).containsEntry("attemptKind", "RECOVERY");
		assertThat(vidas(e)).containsEntry("lives", 0).containsEntry("reserved_lives", 0);
		EconomyInvariants.assertHold(jdbc, e.cohorte());
	}

	/** Criterio 22: desaprobado no cambia nada; aprobado suma una vida con el intento de referencia, sin monedas ni XP. */
	@Test
	void aprobarla_suma_una_vida_sin_monedas_ni_xp_y_desaprobarla_nada() {
		Escenario e = escenario(0, 100);
		perderLaVida(e);
		Object saldo = vidas(e).get("balance");

		Map<String, Object> desaprobado = intentar(e.curso().alumno(), e.recuperacion());
		assertThat(desaprobado).containsEntry("passed", false).containsEntry("lifeRecovered", false)
				.containsEntry("lifeAtStake", false).containsEntry("lifeLost", false);
		assertThat(vidas(e)).containsEntry("lives", 0);
		assertThat(asientos(e)).isEmpty();

		Map<String, Object> aprobado = intentar(e.curso().alumno(), e.recuperacion());
		assertThat(aprobado).containsEntry("passed", true).containsEntry("lifeRecovered", true)
				.containsEntry("attemptKind", "RECOVERY").containsEntry("coinsAwarded", 0).containsEntry("xpAwarded", 0);
		assertThat(vidas(e)).containsEntry("lives", 1);
		assertThat(vidas(e).get("balance")).isEqualTo(saldo);
		assertThat(asientos(e)).containsExactly(UUID.fromString((String) aprobado.get("id")));
		assertThat(body(mio(e.curso().alumno(), e.cohorte()).expectStatus().isOk()).get("xp"))
				.isEqualTo(Map.of("challenges", 0, "credited", 0, "total", 0));
		EconomyInvariants.assertHold(jdbc, e.cohorte());
	}

	/** Criterio 23: cada recuperación aprobada devuelve su vida, también la segunda vez. */
	@Test
	void aprobarla_de_nuevo_despues_de_perder_la_vida_vuelve_a_sumar() {
		Escenario e = escenario();
		perderLaVida(e);
		intentar(e.curso().alumno(), e.recuperacion());
		assertThat(vidas(e)).containsEntry("lives", 1);
		problemaDeVidas(e);

		// Los gratis ya se usaron: el próximo intento desaprobado se lleva la vida recuperada.
		intentar(e.curso().alumno(), e.pierde());
		assertThat(vidas(e)).containsEntry("lives", 0);
		assertThat(intentar(e.curso().alumno(), e.recuperacion())).containsEntry("lifeRecovered", true);

		assertThat(vidas(e)).containsEntry("lives", 1);
		assertThat(asientos(e)).hasSize(2);
		EconomyInvariants.assertHold(jdbc, e.cohorte());
	}

	/** Criterio 24: si llega al máximo entre que abre y aprueba, no suma ni hay asiento, y el intento se corrige. */
	@Test
	void en_el_maximo_al_aprobar_no_suma_y_el_intento_queda_corregido() {
		Escenario e = escenario();
		perderLaVida(e);
		UUID intento = id(abrir(e.curso().alumno(), e.recuperacion()).expectStatus().isCreated());
		TenantScope.run(e.escuela().id(), () -> transaction.executeWithoutResult(tx -> ledger.creditPurchasedLives(
				new LivesPurchase(e.cohorte(), e.curso().alumnoId(), 3, UUID.randomUUID()))));

		assertThat(body(entregar(e.curso().alumno(), intento).expectStatus().isOk())).containsEntry("status", "GRADED")
				.containsEntry("passed", true).containsEntry("lifeRecovered", false);

		assertThat(vidas(e)).containsEntry("lives", 3);
		assertThat(asientos(e)).isEmpty();
		EconomyInvariants.assertHold(jdbc, e.cohorte());
	}

	/**
	 * Criterio 25: dos entregas a la vez. El test toma la fila del resultado, larga las dos, espera a que las dos estén
	 * trabadas en ella ({@code pg_stat_activity}) y suelta: se corrige una vez y hay un solo asiento.
	 */
	@Test
	void dos_entregas_a_la_vez_dejan_un_solo_asiento() throws Exception {
		Escenario e = escenario();
		perderLaVida(e);
		UUID intento = id(abrir(e.curso().alumno(), e.recuperacion()).expectStatus().isCreated());

		List<EntityExchangeResult<Map<String, Object>>> respuestas = cruzar(e.recuperacion(), intento, e);

		assertThat(respuestas).extracting(r -> r.getStatus().value()).containsExactly(200, 200);
		assertThat(respuestas.get(0).getResponseBody()).isEqualTo(respuestas.get(1).getResponseBody())
				.containsEntry("lifeRecovered", true);
		assertThat(asientos(e)).containsExactly(intento);
		assertThat(vidas(e)).containsEntry("lives", 1);
		EconomyInvariants.assertHold(jdbc, e.cohorte());
	}

	/**
	 * Los intentos de recuperación no cuentan para los intentos gratis ni como "ya aprobó" (spec, "Recuperación"; hallazgo
	 * 3 de la revisión, {@code criterio-sin-test}). Se llega por la API: dos de recuperación (uno desaprobado y otro
	 * aprobado), el docente pasa el nodo a {@code STANDARD} y el alumno abre uno normal. Es el número 3, pero el primero
	 * normal: gratis (sin vida en juego, aunque tiene la recuperada) y con premio, porque no aprobó ninguno normal.
	 */
	@Test
	void los_de_recuperacion_no_cuentan_para_los_gratis_ni_como_ya_aprobo() {
		Escenario e = escenario(0, 100, 100);
		perderLaVida(e);
		assertThat(intentar(e.curso().alumno(), e.recuperacion())).containsEntry("passed", false);
		assertThat(intentar(e.curso().alumno(), e.recuperacion())).containsEntry("passed", true)
				.containsEntry("lifeRecovered", true);
		assertThat(vidas(e)).containsEntry("lives", 1);
		UUID seccionDelNodo = jdbc.queryForObject("SELECT section_id FROM roadmap_node WHERE id = ?", UUID.class, e.nodo());
		Camino.reemplazarNodo(e.curso().docente(), e.nodo(), Map.of("sectionId", seccionDelNodo, "type", "CHALLENGE",
				"challengeId", e.recuperacion(), "livesPolicy", "STANDARD")).expectStatus().isOk();

		Map<String, Object> normal = body(abrir(e.curso().alumno(), e.recuperacion()).expectStatus().isCreated());
		assertThat(normal).containsEntry("attemptKind", "NORMAL").containsEntry("number", 3)
				.containsEntry("lifeAtStake", false);
		assertThat(vidas(e)).containsEntry("lives", 1).containsEntry("reserved_lives", 0);
		Map<String, Object> aprobado = body(entregar(e.curso().alumno(), UUID.fromString((String) normal.get("id")))
				.expectStatus().isOk());
		assertThat(aprobado).containsEntry("passed", true).containsEntry("attemptKind", "NORMAL");
		assertThat(((Number) aprobado.get("coinsAwarded")).doubleValue()).as("monedas del primer aprobado normal")
				.isPositive();
		assertThat(((Number) aprobado.get("xpAwarded")).intValue()).as("XP del primer aprobado normal").isPositive();
		EconomyInvariants.assertHold(jdbc, e.cohorte());
	}

	// --- Armado ---

	/** Una vida (máximo 3), un desafío que se desaprueba siempre y un nodo de recuperación con esas notas. */
	private Escenario escenario(double... notasDeLaRecuperacion) {
		TestOrganization escuela = organizations.create();
		Desafios.parametro(escuela, "PAR-12", Map.of("initial_lives", 1, "max_lives", 3));
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		UUID pierde = publicado(curso, contenido, Map.of());
		contenido.programar(pierde).notaFija(0);
		UUID recuperacion = publicado(curso, contenido, Map.of(), notasDeLaRecuperacion);
		UUID s = seccion(curso.docente(), cohorte, "Unidad 1");
		UUID nodo = Desafios.id(crearNodo(curso.docente(), s, Map.of("type", "CHALLENGE", "livesPolicy", "RECOVERY",
				"challengeId", recuperacion)).expectStatus().isCreated());
		return new Escenario(escuela, curso, cohorte, pierde, recuperacion, nodo);
	}

	private record Escenario(TestOrganization escuela, Desafios.Curso curso, UUID cohorte, UUID pierde,
			UUID recuperacion, UUID nodo) {
	}

	/** El intento gratis y el que pone la vida, los dos desaprobados: queda en cero. */
	private void perderLaVida(Escenario e) {
		intentar(e.curso().alumno(), e.pierde());
		assertThat(intentar(e.curso().alumno(), e.pierde())).containsEntry("lifeLost", true);
		assertThat(vidas(e)).containsEntry("lives", 0);
	}

	private void problemaDeVidas(Escenario e) {
		assertThat(body(abrir(e.curso().alumno(), e.recuperacion()).expectStatus().isEqualTo(409)))
				.containsEntry("type", Desafios.PROBLEM + "challenge-locked").containsEntry("reason", "LIVES_AVAILABLE");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM challenges_attempt WHERE challenge_id = ? AND status = 'OPEN'",
				Integer.class, e.recuperacion())).isZero();
	}

	private Map<String, Object> vidas(Escenario e) {
		return cuenta(jdbc, e.cohorte(), e.curso().alumnoId());
	}

	/** Los intentos de referencia de los asientos {@code RECOVERY_CREDIT} del alumno, del más viejo al más nuevo. */
	private List<UUID> asientos(Escenario e) {
		return jdbc.queryForList("SELECT l.reference_id FROM economy_life_entry l JOIN economy_account a"
				+ " ON a.id = l.account_id WHERE a.cohort_id = ? AND a.student_id = ? AND l.type = 'RECOVERY_CREDIT'"
				+ " ORDER BY l.created_at, l.id", UUID.class, e.cohorte(), e.curso().alumnoId());
	}

	private List<EntityExchangeResult<Map<String, Object>>> cruzar(UUID desafio, UUID intento, Escenario e)
			throws Exception {
		CountDownLatch tomada = new CountDownLatch(1);
		CountDownLatch soltar = new CountDownLatch(1);
		ExecutorService hilos = Executors.newFixedThreadPool(3);
		try {
			Future<?> bloqueo = hilos.submit(() -> transaction.executeWithoutResult(tx -> {
				jdbc.queryForList("SELECT id FROM challenges_result WHERE challenge_id = ? FOR UPDATE", desafio);
				tomada.countDown();
				try {
					soltar.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
				}
			}));
			assertThat(tomada.await(10, TimeUnit.SECONDS)).isTrue();
			Future<EntityExchangeResult<Map<String, Object>>> a = hilos.submit(
					() -> entregar(e.curso().alumno(), intento).expectBody(MAPA).returnResult());
			Future<EntityExchangeResult<Map<String, Object>>> b = hilos.submit(
					() -> entregar(e.curso().alumno(), intento).expectBody(MAPA).returnResult());
			for (int i = 0; i < 200 && esperandoResultado() < 2; i++) {
				Thread.sleep(50);
			}
			assertThat(esperandoResultado()).as("las dos entregas esperan la fila del resultado").isEqualTo(2);
			soltar.countDown();
			bloqueo.get(10, TimeUnit.SECONDS);
			List<EntityExchangeResult<Map<String, Object>>> respuestas = new ArrayList<>();
			respuestas.add(a.get(20, TimeUnit.SECONDS));
			respuestas.add(b.get(20, TimeUnit.SECONDS));
			return respuestas;
		} finally {
			soltar.countDown();
			hilos.shutdownNow();
		}
	}

	private int esperandoResultado() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database()"
				+ " AND wait_event_type = 'Lock' AND query ILIKE '%challenges_result%'", Integer.class);
	}
}
