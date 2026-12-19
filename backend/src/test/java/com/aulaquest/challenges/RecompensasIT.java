package com.aulaquest.challenges;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.cuenta;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/** Monedas, XP y vidas al cerrar un intento (criterios 17 a 20), con las invariantes de economy al final. */
@IntegrationTest
class RecompensasIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final DesafiosIT.Oyente oyente;
	private final JdbcTemplate jdbc;

	@Autowired
	RecompensasIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, DesafiosIT.Oyente oyente,
			JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.oyente = oyente;
		this.jdbc = jdbc;
	}

	/** Criterio 17: PAR-03 por obligatoriedad, XP redondeada con tope y un CHALLENGE_CREDIT con el intento. */
	@Test
	void aprobar_por_primera_vez_paga_las_monedas_de_par03_y_calcula_la_xp() {
		Desafios.Curso curso = Desafios.curso(organizations.create());

		Map<String, Object> ochenta = intentar(curso.alumno(), publicado(curso, contenido, Map.of(), 80));
		assertThat(ochenta).containsEntry("passed", true).containsEntry("coinsAwarded", 50).containsEntry("xpAwarded", 200);
		UUID intento = UUID.fromString((String) ochenta.get("id"));
		assertThat(jdbc.queryForMap("SELECT type, amount FROM economy_coin_entry WHERE reference_id = ?", intento))
				.containsEntry("type", "CHALLENGE_CREDIT");
		assertThat(jdbc.queryForObject("SELECT amount FROM economy_coin_entry WHERE reference_id = ?", String.class,
				intento)).isEqualTo("50.00");
		assertThat(oyente.corregidos(intento)).singleElement()
				.satisfies(e -> assertThat(e.coinsAwarded()).isEqualTo(50))
				.satisfies(e -> assertThat(e.xpAwarded()).isEqualTo(200));

		assertThat(intentar(curso.alumno(), publicado(curso, contenido, Map.of(), 100))).containsEntry("xpAwarded", 250);
		assertThat(intentar(curso.alumno(), publicado(curso, contenido, Map.of(), 99.9))).containsEntry("xpAwarded", 249);
		assertThat(intentar(curso.alumno(), publicado(curso, contenido, Map.of("mandatory", true), 80)))
				.containsEntry("coinsAwarded", 100);
		assertThat(intentar(curso.alumno(), publicado(curso, contenido, Map.of("coins", 70, "xp", 1000), 80)))
				.containsEntry("coinsAwarded", 70).containsEntry("xpAwarded", 800);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId()).get("balance").toString()).isEqualTo("320.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 18: aprobar otra vez no paga y ese intento no pone vida en juego. */
	@Test
	void quien_ya_aprobo_no_cobra_otra_vez_ni_pone_una_vida() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 80, 95);
		intentar(curso.alumno(), desafio);

		Map<String, Object> otraVez = intentar(curso.alumno(), desafio);

		assertThat(otraVez).containsEntry("number", 2).containsEntry("lifeAtStake", false).containsEntry("passed", true)
				.containsEntry("coinsAwarded", 0).containsEntry("xpAwarded", 0).containsEntry("lifeLost", false);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 3);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId()).get("balance").toString()).isEqualTo("50.00");
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 19: con la vida en juego, desaprobar la pierde (CHALLENGE_DEBIT) y aprobar la devuelve sin asiento. */
	@Test
	void la_vida_en_juego_se_pierde_al_desaprobar_y_vuelve_al_aprobar() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID desafio = publicado(curso, contenido, Map.of(), 10, 20, 90);
		intentar(curso.alumno(), desafio);

		Map<String, Object> pierde = intentar(curso.alumno(), desafio);
		assertThat(pierde).containsEntry("lifeAtStake", true).containsEntry("lifeLost", true);
		UUID perdido = UUID.fromString((String) pierde.get("id"));
		assertThat(jdbc.queryForMap("SELECT type, quantity FROM economy_life_entry WHERE reference_id = ?", perdido))
				.containsEntry("type", "CHALLENGE_DEBIT").containsEntry("quantity", -1);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 2)
				.containsEntry("reserved_lives", 0);

		UUID tercero = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("reserved_lives", 1);
		assertThat(body(entregar(curso.alumno(), tercero).expectStatus().isOk())).containsEntry("passed", true)
				.containsEntry("lifeLost", false);
		assertThat(cuenta(jdbc, curso.cohorte().id(), curso.alumnoId())).containsEntry("lives", 2)
				.containsEntry("reserved_lives", 0);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM economy_life_entry WHERE reference_id = ?", Integer.class,
				tercero)).isZero();
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}

	/** Criterio 20: se pagan las monedas congeladas al abrir. */
	@Test
	void un_par03_cambiado_despues_de_abrir_no_cambia_lo_que_se_paga() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID desafio = publicado(curso, contenido, Map.of(), 80);
		UUID intento = id(abrir(curso.alumno(), desafio).expectStatus().isCreated());

		Desafios.parametro(escuela, "PAR-03", Map.of("mandatory", 300, "optional", 200));
		Desafios.parametro(escuela, "PAR-01", Map.of("easy", 10, "medium", 20, "hard", 30));

		assertThat(body(entregar(curso.alumno(), intento).expectStatus().isOk())).containsEntry("coinsAwarded", 50)
				.containsEntry("xpAwarded", 200);
		// El siguiente desafío ya usa los nuevos.
		assertThat(intentar(curso.alumno(), publicado(curso, contenido, Map.of(), 100))).containsEntry("coinsAwarded", 200)
				.containsEntry("xpAwarded", 20);
		EconomyInvariants.assertHold(jdbc, curso.cohorte().id());
	}
}
