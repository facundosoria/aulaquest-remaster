package com.aulaquest.challenges;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.aulaquest.challenges.spi.AttemptOpeningCondition;
import com.aulaquest.challenges.spi.OpeningDecision;
import com.aulaquest.challenges.spi.OpeningRequest;
import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.problema;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Las condiciones de apertura de otros módulos ({@code roadmap/T4}): niega → 409 {@code challenge-locked} sin intento
 * ni vida reservada; retomar el abierto no pregunta; lo que deja abrir abre como siempre.
 */
@IntegrationTest
public class CondicionAperturaIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final Condicion condicion;
	private final JdbcTemplate jdbc;
	private final List<UUID> programados = new CopyOnWriteArrayList<>();

	@Autowired
	CondicionAperturaIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, Condicion condicion,
			JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.condicion = condicion;
		this.jdbc = jdbc;
	}

	/** La condición la comparten todos los IT del contexto: vuelve a dejar abrir todo. */
	@AfterEach
	void olvidar() {
		programados.forEach(condicion::olvidar);
	}

	@Test
	void si_la_condicion_niega_es_409_sin_intento_ni_vida_reservada() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 0, 0);
		programar(desafio, OpeningDecision.allow());
		intentar(curso.alumno(), desafio);

		// El segundo pondría una vida en juego (sin reintentos gratis).
		programar(desafio, OpeningDecision.deny("RULE_NOT_MET"));
		Map<String, Object> problema = body(abrir(curso.alumno(), desafio).expectStatus().isEqualTo(409));

		assertThat(problema).containsEntry("type", Desafios.PROBLEM + "challenge-locked")
				.containsEntry("reason", "RULE_NOT_MET");
		Condicion.Pregunta pregunta = condicion.preguntas(desafio).getLast();
		assertThat(pregunta.request().challengeId()).isEqualTo(desafio);
		assertThat(pregunta.request().cohortId()).isEqualTo(curso.cohorte().id());
		assertThat(pregunta.request().studentId()).isEqualTo(curso.alumnoId());
		// Cuando la preguntaron, en la transacción de la apertura, el intento 2 no existía ni había vida reservada.
		assertThat(pregunta.vidasReservadas()).isZero();
		assertThat(pregunta.intentos()).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM challenges_attempt WHERE challenge_id = ?", Integer.class,
				desafio)).isEqualTo(1);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("reserved_lives", 0);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());

		programar(desafio, OpeningDecision.allow());
		assertThat(body(abrir(curso.alumno(), desafio).expectStatus().isCreated())).containsEntry("number", 2)
				.containsEntry("lifeAtStake", true);
	}

	@Test
	void retomar_el_intento_abierto_no_pregunta() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of("timeLimitMinutes", 30));
		programar(desafio, OpeningDecision.allow());
		Map<String, Object> abierto = body(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		programar(desafio, OpeningDecision.deny("RULE_NOT_MET"));
		Map<String, Object> otraVez = body(abrir(curso.alumno(), desafio).expectStatus().isOk());

		assertThat(otraVez.get("id")).isEqualTo(abierto.get("id"));
		assertThat(condicion.preguntas(desafio)).hasSize(1);
	}

	/**
	 * Lo que deja abrir abre como siempre; un {@code RECOVERY} abre un intento de recuperación, que no pone vida en juego
	 * aunque se acabaron los gratis (desde {@code roadmap/T7}; en T4 este test esperaba un intento normal).
	 */
	@Test
	void si_ninguna_condicion_niega_abre_como_siempre() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID sinOpinion = publicado(curso, contenido, Map.of(), 0, 0);
		intentar(curso.alumno(), sinOpinion);
		assertThat(body(abrir(curso.alumno(), sinOpinion).expectStatus().isCreated())).containsEntry("number", 2)
				.containsEntry("lifeAtStake", true);
		assertThat(condicion.preguntas(sinOpinion)).isEmpty();

		UUID recuperacion = publicado(curso, contenido, Map.of(), 0, 0);
		programar(recuperacion, OpeningDecision.allowRecovery());
		intentar(curso.alumno(), recuperacion);
		assertThat(body(abrir(curso.alumno(), recuperacion).expectStatus().isCreated())).containsEntry("number", 2)
				.containsEntry("lifeAtStake", false).containsEntry("attemptKind", "RECOVERY");
		assertThat(condicion.preguntas(recuperacion)).hasSize(2);
	}

	@Test
	void la_condicion_no_cambia_los_otros_rechazos() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID borrador = Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of());
		contenido.programar(borrador);
		programar(borrador, OpeningDecision.deny("RULE_NOT_MET"));

		problema(abrir(curso.alumno(), borrador), 409, "challenge-not-open");
		assertThat(condicion.preguntas(borrador)).isEmpty();
	}

	private void programar(UUID desafio, OpeningDecision decision) {
		programados.add(desafio);
		condicion.programar(desafio, decision);
	}

	/**
	 * La condición de prueba: un {@code @Bean} de {@code PostgresTestConfiguration}, porque {@code @IntegrationTest} no
	 * admite {@code @Import}. Un desafío que nadie programó lo deja abrir sin anotar nada; uno programado anota cada
	 * pregunta con lo que había en la base en ese momento, leído en la transacción de la apertura (sin bloquear).
	 */
	public static final class Condicion implements AttemptOpeningCondition {

		private final JdbcTemplate jdbc;
		private final Map<UUID, OpeningDecision> decisiones = new ConcurrentHashMap<>();
		private final Map<UUID, List<Pregunta>> preguntas = new ConcurrentHashMap<>();

		public Condicion(JdbcTemplate jdbc) {
			this.jdbc = jdbc;
		}

		/** @param intentos los del alumno en el desafío; {@code vidasReservadas}, las de su cuenta (0 si no la tiene) */
		public record Pregunta(OpeningRequest request, int intentos, int vidasReservadas) {
		}

		public void programar(UUID challengeId, OpeningDecision decision) {
			decisiones.put(challengeId, decision);
		}

		public void olvidar(UUID challengeId) {
			decisiones.remove(challengeId);
			preguntas.remove(challengeId);
		}

		public List<Pregunta> preguntas(UUID challengeId) {
			return preguntas.getOrDefault(challengeId, List.of());
		}

		@Override
		public OpeningDecision check(OpeningRequest request) {
			OpeningDecision decision = decisiones.get(request.challengeId());
			if (decision == null) {
				return OpeningDecision.allow();
			}
			Integer intentos = jdbc.queryForObject(
					"SELECT count(*) FROM challenges_attempt WHERE challenge_id = ? AND student_id = ?", Integer.class,
					request.challengeId(), request.studentId());
			int reservadas = jdbc.queryForList(
					"SELECT reserved_lives FROM economy_account WHERE cohort_id = ? AND student_id = ?", Integer.class,
					request.cohortId(), request.studentId()).stream().findFirst().orElse(0);
			preguntas.computeIfAbsent(request.challengeId(), id -> new CopyOnWriteArrayList<>())
					.add(new Pregunta(request, intentos, reservadas));
			return decision;
		}
	}
}
