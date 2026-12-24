package com.aulaquest.challenges;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.Consultas;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.abrir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** La planilla ({@code challenges-notas/spec.md}, criterios 4, 5 y 6, y la celda del 28). */
@IntegrationTest
class PlanillaIT {

	private static final String PLANILLA = Desafios.BASE + "/cohorts/{id}/grades";
	private static final String MIA = PLANILLA + "/me";

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final DesafiosIT.Contenido teorico;
	private final ContenidoPractico practico;
	private final JdbcTemplate jdbc;

	@Autowired
	private CohortRoster padron;

	@Autowired
	PlanillaIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			DesafiosIT.Contenido teorico, ContenidoPractico practico, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.teorico = teorico;
		this.practico = practico;
		this.jdbc = jdbc;
	}

	@Test
	void una_fila_por_alumno_que_cursa_con_sus_notas_y_la_nota_final() {
		Desafios.Curso curso = curso();
		UUID primero = obligatorio(curso, "Alfa", 80);
		UUID segundo = obligatorio(curso, "Beta", 50);
		UUID optativo = publicado(curso, teorico, Map.of("title", "Gama", "mandatory", false), 100);
		intentar(curso.alumno(), primero);
		intentar(curso.alumno(), segundo);
		intentar(curso.alumno(), optativo);
		Desafios.Cuenta sinIntentos = validado(curso, "Segunda");
		Desafios.Cuenta pendiente = desafios.cuenta(curso.escuela(), Role.STUDENT, "Pendiente");
		Desafios.inscribir(pendiente.client(), curso.cohorte(), "P-1");
		Desafios.Cuenta retirado = desafios.cuenta(curso.escuela(), Role.STUDENT, "Retirado");
		Desafios.retirar(curso.docente(),
				Desafios.validado(curso.docente(), retirado.client(), curso.cohorte(), "R-1"));

		Map<String, Object> planilla = planilla(curso.docente(), curso);

		assertThat(columnas(planilla)).extracting(c -> c.get("title"), c -> c.get("mandatory"))
				.containsExactly(tuple("Alfa", true), tuple("Beta", true), tuple("Gama", false));
		assertThat(filas(planilla)).extracting(f -> f.get("accountId"), f -> f.get("finalScore"),
				f -> f.get("finalGradeStatus")).containsExactly(
						tuple(curso.alumnoId().toString(), 65.0, "APPROVED"),
						tuple(sinIntentos.id().toString(), null, "NOT_STARTED"));
		assertThat(celdas(filas(planilla).getFirst())).extracting(c -> c.get("status"), c -> c.get("countedScore"),
				c -> c.get("attempts")).containsExactly(tuple("PASSED", 80.0, 1), tuple("FAILED", 50.0, 1),
						tuple("PASSED", 100.0, 1));
	}

	/** Criterio 4: borradores, archivados, recuperación y anulados. */
	@Test
	void un_archivado_va_solo_si_alguien_lo_rindio_y_no_cuentan_recuperacion_ni_anulados() {
		Desafios.Curso curso = curso();
		Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of("title", "Borrador", "mandatory", true));
		UUID sinRendir = obligatorio(curso, "Archivado sin rendir");
		Desafios.archivar(curso.docente(), sinRendir).expectStatus().isOk();
		UUID rendido = obligatorio(curso, "Archivado rendido", 90);
		intentar(curso.alumno(), rendido);
		Desafios.archivar(curso.docente(), rendido).expectStatus().isOk();
		UUID recuperado = obligatorio(curso, "Con recuperación", 90);
		UUID intento = Desafios.id(abrir(curso.alumno(), recuperado).expectStatus().isCreated());
		jdbc.update("UPDATE challenges_attempt SET kind = 'RECOVERY', life_at_stake = false, reward_coins = 0,"
				+ " reward_xp_max = 0 WHERE id = ?", intento);
		entregar(curso.alumno(), intento).expectStatus().isOk();
		UUID anulado = obligatorio(curso, "Con anulado", 90);
		UUID aAnular = UUID.fromString((String) intentar(curso.alumno(), anulado).get("id"));
		Desafios.post(curso.docente(), Desafios.BASE + "/attempts/{id}/annulment",
				Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "reason", "x"), aAnular).expectStatus().isOk();

		Map<String, Object> planilla = planilla(curso.docente(), curso);

		assertThat(columnas(planilla)).extracting(c -> c.get("title"))
				.containsExactly("Archivado rendido", "Con anulado", "Con recuperación");
		Map<String, Object> fila = filas(planilla).getFirst();
		assertThat(celdas(fila)).extracting(c -> c.get("status"), c -> c.get("attempts"))
				.containsExactly(tuple("PASSED", 1), tuple("NOT_STARTED", 0), tuple("NOT_STARTED", 0));
		assertThat(fila).containsEntry("finalScore", 90.0).containsEntry("finalGradeStatus", "IN_PROGRESS");
	}

	@Test
	void algo_en_correccion_deja_la_cursada_en_curso() {
		Desafios.Curso curso = curso();
		intentar(curso.alumno(), obligatorio(curso, "Alfa", 90));
		UUID optativo = publicado(curso, teorico, Map.of("title", "Beta", "mandatory", false), 90);
		teorico.programar(optativo).notaPendiente();
		entregar(curso.alumno(), Desafios.id(abrir(curso.alumno(), optativo).expectStatus().isCreated()))
				.expectStatus().isOk();

		Map<String, Object> fila = filas(planilla(curso.docente(), curso)).getFirst();

		assertThat(fila).containsEntry("finalScore", 90.0).containsEntry("finalGradeStatus", "IN_PROGRESS");
		assertThat(celdas(fila).get(1)).containsEntry("status", "IN_PROGRESS").containsEntry("gradingPending", true);
	}

	/** Lo que está en corrección frena la nota aunque sea de recuperación, que no cuenta como intento. */
	@Test
	void una_recuperacion_en_correccion_tambien_deja_la_cursada_en_curso() {
		Desafios.Curso curso = curso();
		intentar(curso.alumno(), obligatorio(curso, "Alfa", 90));
		UUID optativo = publicado(curso, teorico, Map.of("title", "Beta", "mandatory", false), 90);
		teorico.programar(optativo).notaPendiente();
		UUID intento = Desafios.id(abrir(curso.alumno(), optativo).expectStatus().isCreated());
		recuperacion(intento);
		entregar(curso.alumno(), intento).expectStatus().isOk();

		Map<String, Object> fila = filas(planilla(curso.docente(), curso)).getFirst();

		assertThat(fila).containsEntry("finalGradeStatus", "IN_PROGRESS");
		assertThat(celdas(fila).get(1)).containsEntry("status", "NOT_STARTED").containsEntry("attempts", 0)
				.containsEntry("gradingPending", true);
	}

	@Test
	void con_un_intento_abierto_la_celda_sigue_en_curso_aunque_no_le_queden_gratis() {
		Desafios.Curso curso = curso();
		UUID desafio = publicado(curso, teorico, Map.of("title", "Alfa", "mandatory", true, "retries", 0), 30, 30);
		intentar(curso.alumno(), desafio);
		assertThat(celdas(filas(planilla(curso.docente(), curso)).getFirst()).getFirst())
				.containsEntry("status", "FAILED");

		abrir(curso.alumno(), desafio).expectStatus().isCreated();

		Map<String, Object> fila = filas(planilla(curso.docente(), curso)).getFirst();
		assertThat(fila).containsEntry("finalGradeStatus", "IN_PROGRESS");
		assertThat(celdas(fila).getFirst()).containsEntry("status", "IN_PROGRESS").containsEntry("attempts", 2);
	}

	/** Un archivado con solo anulados, cancelados o de recuperación no se rindió: ni para el personal ni para él. */
	@Test
	void un_archivado_sin_un_intento_que_cuente_no_es_columna() {
		Desafios.Curso curso = curso();
		UUID anulado = obligatorio(curso, "Anulado", 90);
		UUID aAnular = UUID.fromString((String) intentar(curso.alumno(), anulado).get("id"));
		Desafios.post(curso.docente(), Desafios.BASE + "/attempts/{id}/annulment",
				Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "reason", "x"), aAnular).expectStatus().isOk();
		UUID cancelado = obligatorio(curso, "Cancelado");
		jdbc.update("UPDATE challenges_attempt SET status = 'CANCELLED', closed_at = now(), closed_by = 'STUDENT'"
				+ " WHERE id = ?", Desafios.id(abrir(curso.alumno(), cancelado).expectStatus().isCreated()));
		UUID recuperado = obligatorio(curso, "Recuperación", 90);
		UUID intento = Desafios.id(abrir(curso.alumno(), recuperado).expectStatus().isCreated());
		recuperacion(intento);
		entregar(curso.alumno(), intento).expectStatus().isOk();
		for (UUID desafio : List.of(anulado, cancelado, recuperado)) {
			Desafios.archivar(curso.docente(), desafio).expectStatus().isOk();
		}

		assertThat(columnas(planilla(curso.docente(), curso))).isEmpty();
		assertThat(celdas(body(Desafios.get(curso.alumno(), MIA, curso.cohorte().id()).expectStatus().isOk())))
				.isEmpty();
	}

	/** Un archivado ya no se puede pedir: la fila propia dice de qué es cada celda. */
	@Test
	void la_fila_propia_dice_el_titulo_y_si_era_obligatorio() {
		Desafios.Curso curso = curso();
		UUID archivado = obligatorio(curso, "Alfa", 70);
		intentar(curso.alumno(), archivado);
		Desafios.archivar(curso.docente(), archivado).expectStatus().isOk();
		publicado(curso, teorico, Map.of("title", "Beta", "mandatory", false), 100);

		Map<String, Object> mia = body(Desafios.get(curso.alumno(), MIA, curso.cohorte().id()).expectStatus().isOk());

		assertThat(celdas(mia)).extracting(c -> c.get("title"), c -> c.get("mandatory"))
				.containsExactly(tuple("Alfa", true), tuple("Beta", false));
		assertThat(celdas(filas(planilla(curso.docente(), curso)).getFirst()).getFirst())
				.doesNotContainKeys("title", "mandatory");
	}

	/** Lo mismo que la lista: ni un pendiente ni alguien pedido desde otra organización. */
	@Test
	void pedir_un_alumno_del_padron_da_lo_mismo_que_la_lista() {
		Desafios.Curso curso = curso();
		Desafios.Cuenta pendiente = desafios.cuenta(curso.escuela(), Role.STUDENT, "Pendiente");
		Desafios.inscribir(pendiente.client(), curso.cohorte(), "P-1");
		UUID cohorte = curso.cohorte().id();

		TenantScope.run(curso.escuela().id(), () -> {
			assertThat(padron.validatedStudent(cohorte, curso.alumnoId()))
					.contains(padron.validatedStudents(cohorte).getFirst());
			assertThat(padron.validatedStudent(cohorte, pendiente.id())).isEmpty();
		});
		assertThat(TenantScope.call(organizations.create().id(),
				() -> padron.validatedStudent(cohorte, curso.alumnoId()))).isEmpty();
	}

	/** Criterio 5. */
	@Test
	void la_ven_el_personal_con_papel_y_el_administrador_y_nadie_mas() {
		Desafios.Curso curso = curso();
		obligatorio(curso, "Alfa");
		Desafios.Cuenta lector = desafios.cuenta(curso.escuela(), Role.PROFESSOR, "Lector");
		Desafios.asignar(curso.docente(), curso.cohorte(), lector.id(), "PROFESSOR_READ_ONLY");
		Desafios.Cuenta ajeno = desafios.cuenta(curso.escuela(), Role.PROFESSOR, "Ajeno");
		RestTestClient otraEscuela = organizations.create().as(Role.PROFESSOR);

		for (RestTestClient quien : List.of(curso.docente(), lector.client(), curso.escuela().as(Role.ADMIN))) {
			assertThat(filas(planilla(quien, curso))).hasSize(1);
		}
		ver(ajeno.client(), curso).expectStatus().isForbidden();
		ver(curso.alumno(), curso).expectStatus().isForbidden();
		ver(otraEscuela, curso).expectStatus().isNotFound();
		Desafios.get(otraEscuela, MIA, curso.cohorte().id()).expectStatus().isForbidden();
		Desafios.get(curso.docente(), MIA, curso.cohorte().id()).expectStatus().isForbidden();
	}

	/** Otra cohorte: ni se mezclan sus desafíos y alumnos ni la ve quien no tiene papel en ella. */
	@Test
	void lo_de_otra_cohorte_no_aparece_ni_se_puede_ver() {
		Desafios.Curso curso = curso();
		obligatorio(curso, "Alfa");
		Desafios.Cuenta otroDocente = desafios.cuenta(curso.escuela(), Role.PROFESSOR, "Otro");
		Desafios.Cohorte otra = Desafios.cohorteActiva(otroDocente.client());
		Desafios.Cuenta deOtra = desafios.cuenta(curso.escuela(), Role.STUDENT, "DeOtra");
		Desafios.validado(otroDocente.client(), deOtra.client(), otra, "O-1");
		Desafios.crear(otroDocente.client(), otra.id(), Map.of("title", "De la otra", "mandatory", true));

		Map<String, Object> planilla = planilla(curso.docente(), curso);

		assertThat(columnas(planilla)).extracting(c -> c.get("title")).containsExactly("Alfa");
		assertThat(filas(planilla)).extracting(f -> f.get("accountId")).containsExactly(curso.alumnoId().toString());
		Desafios.get(curso.docente(), PLANILLA, otra.id()).expectStatus().isForbidden();
		Desafios.get(otroDocente.client(), PLANILLA, curso.cohorte().id()).expectStatus().isForbidden();
		Desafios.get(deOtra.client(), MIA, curso.cohorte().id()).expectStatus().isForbidden();
	}

	@Test
	void el_alumno_ve_solo_su_fila_y_sin_lo_que_no_puede_ver() {
		Desafios.Curso curso = curso();
		Desafios.Cuenta otro = validado(curso, "Otro");
		UUID archivado = obligatorio(curso, "Archivado que rindió otro", 90);
		intentar(otro.client(), archivado);
		Desafios.archivar(curso.docente(), archivado).expectStatus().isOk();
		Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of("title", "Borrador"));
		intentar(curso.alumno(), obligatorio(curso, "Alfa", 70));

		Map<String, Object> mia = body(Desafios.get(curso.alumno(), MIA, curso.cohorte().id()).expectStatus().isOk());

		assertThat(mia).containsEntry("accountId", curso.alumnoId().toString()).containsEntry("finalScore", 70.0)
				.containsEntry("finalGradeStatus", "APPROVED");
		assertThat(celdas(mia)).singleElement().satisfies(c -> assertThat(c).containsEntry("countedScore", 70.0));
		assertThat(body(Desafios.get(otro.client(), MIA, curso.cohorte().id()).expectStatus().isOk()))
				.containsEntry("accountId", otro.id().toString()).containsEntry("finalScore", 90.0);
		// El personal sí ve el archivado, y para él le falta.
		assertThat(filas(planilla(curso.docente(), curso)).getFirst()).containsEntry("finalGradeStatus", "IN_PROGRESS");
		Desafios.retirar(curso.docente(), curso.inscripcion());
		Desafios.get(curso.alumno(), MIA, curso.cohorte().id()).expectStatus().isForbidden();
	}

	/** Criterio 28, la celda. */
	@Test
	void la_nota_automatica_de_un_practico_lleva_el_aviso_solo_para_el_personal() {
		Desafios.Curso curso = curso();
		UUID desafio = Correccion.practicoPublicado(curso, practico, Map.of("title", "Práctico"), 90);
		UUID intento = UUID.fromString((String) intentar(curso.alumno(), desafio).get("id"));

		assertThat(celdas(filas(planilla(curso.docente(), curso)).getFirst()).getFirst())
				.containsEntry("gradeNotice", "ORIENTATIVE").containsEntry("corrected", false);
		assertThat(celdas(body(Desafios.get(curso.alumno(), MIA, curso.cohorte().id()).expectStatus().isOk()))
				.getFirst()).doesNotContainKey("gradeNotice");

		Desafios.post(curso.docente(), Desafios.BASE + "/attempts/{id}/corrections",
				Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "score", 75, "reason", "x"), intento)
				.expectStatus().isOk();

		assertThat(celdas(filas(planilla(curso.docente(), curso)).getFirst()).getFirst())
				.doesNotContainKey("gradeNotice").containsEntry("corrected", true).containsEntry("countedScore", 75.0);
	}

	/** Criterio 6. */
	@Test
	void la_pagina_tiene_tope_y_las_consultas_no_crecen_con_alumnos_ni_desafios() {
		Desafios.Curso curso = curso();
		UUID primero = obligatorio(curso, "Alfa", 90);
		intentar(curso.alumno(), primero);
		ver(curso.docente(), curso).expectStatus().isOk();
		long conUno = Consultas.de(() -> ver(curso.docente(), curso).expectStatus().isOk());

		for (String nombre : List.of("Segunda", "Tercera")) {
			Desafios.Cuenta alumno = validado(curso, nombre);
			UUID desafio = obligatorio(curso, "De " + nombre, 90);
			intentar(alumno.client(), desafio);
		}
		long conTres = Consultas.de(() -> ver(curso.docente(), curso).expectStatus().isOk());

		assertThat(conTres).isEqualTo(conUno);
		Map<String, Object> pagina = body(Desafios.get(curso.docente(), PLANILLA + "?size=1&page=1",
				curso.cohorte().id()).expectStatus().isOk());
		assertThat(filas(pagina)).extracting(f -> f.get("lastNames")).containsExactly("Segunda");
		assertThat(columnas(pagina)).hasSize(3);
		assertThat((Map<?, ?>) pagina.get("students")).extracting("totalItems", "size").containsExactly(3, 1);
		Desafios.get(curso.docente(), PLANILLA + "?size=100", curso.cohorte().id()).expectStatus().isOk();
		for (String consulta : List.of("?size=101", "?size=0", "?page=-1", "?page=2147483647&size=100", "?page=x")) {
			Desafios.get(curso.docente(), PLANILLA + consulta, curso.cohorte().id()).expectStatus().isBadRequest();
		}
		assertThat(filas(body(Desafios.get(curso.docente(), PLANILLA + "?page=9", curso.cohorte().id())
				.expectStatus().isOk()))).isEmpty();
	}

	private void recuperacion(UUID intento) {
		jdbc.update("UPDATE challenges_attempt SET kind = 'RECOVERY', life_at_stake = false, reward_coins = 0,"
				+ " reward_xp_max = 0 WHERE id = ?", intento);
	}

	private Desafios.Curso curso() {
		return Desafios.curso(organizations.create());
	}

	private Desafios.Cuenta validado(Desafios.Curso curso, String apellido) {
		Desafios.Cuenta alumno = desafios.cuenta(curso.escuela(), Role.STUDENT, apellido);
		Desafios.validado(curso.docente(), alumno.client(), curso.cohorte(),
				"L-" + UUID.randomUUID().toString().substring(0, 6));
		return alumno;
	}

	private UUID obligatorio(Desafios.Curso curso, String titulo, double... notas) {
		return publicado(curso, teorico, Map.of("title", titulo, "mandatory", true), notas);
	}

	private static RestTestClient.ResponseSpec ver(RestTestClient quien, Desafios.Curso curso) {
		return Desafios.get(quien, PLANILLA, curso.cohorte().id());
	}

	private static Map<String, Object> planilla(RestTestClient quien, Desafios.Curso curso) {
		return body(ver(quien, curso).expectStatus().isOk());
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> columnas(Map<String, Object> planilla) {
		return (List<Map<String, Object>>) planilla.get("challenges");
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> filas(Map<String, Object> planilla) {
		return (List<Map<String, Object>>) ((Map<String, Object>) planilla.get("students")).get("items");
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> celdas(Map<String, Object> fila) {
		return (List<Map<String, Object>>) fila.get("cells");
	}
}
