package com.aulaquest.courses.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.domain.rules.EnrollmentRules;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CohortTest {

	private static final Instant NOW = Instant.parse("2027-02-10T12:00:00Z");
	private static final LocalDate TODAY = LocalDate.of(2027, 2, 10);
	private static final LocalDate START = TODAY.plusDays(1);
	private static final LocalDate END = START.plusMonths(4);
	private static final UUID CREATOR = UUID.randomUUID();
	private static final CourseBase INGLES = new CourseBase("Inglés I", "ING1", null, null, CREATOR, NOW);

	@Test
	void nace_en_borrador_sin_codigo_y_con_sus_docentes() {
		UUID other = UUID.randomUUID();
		Cohort cohort = new Cohort(INGLES, START, END, null, null,
				List.of(professor(CREATOR, StaffRole.PROFESSOR), professor(other, StaffRole.PROFESSOR_READ_ONLY)),
				TODAY, CREATOR, NOW);

		assertThat(cohort.status()).isEqualTo(CohortStatus.DRAFT);
		assertThat(cohort.invitationCode()).isNull();
		assertThat(cohort.holdsInvitationCode()).isFalse();
		assertThat(cohort.isActive()).isTrue();
		assertThat(cohort.roleOf(CREATOR)).contains(StaffRole.PROFESSOR);
		assertThat(cohort.roleOf(other)).contains(StaffRole.PROFESSOR_READ_ONLY);
		assertThat(cohort.roleOf(UUID.randomUUID())).isEmpty();
		assertThat(cohort.name()).isEqualTo("Inglés I");
		assertThat(cohort.enrollmentRules()).isEqualTo(EnrollmentRules.NONE);
	}

	@Test
	void el_nombre_visible_reemplaza_al_de_la_materia_y_se_compara_por_su_clave() {
		Cohort cohort = cohort("  Inglés I - 2027 ", null);

		assertThat(cohort.name()).isEqualTo("Inglés I - 2027");
		assertThat(cohort.displayNameKey()).isEqualTo("ingles-i-2027");
		assertThat(cohort("   ", null).displayName()).isNull();
		assertThat(cohort("x".repeat(200), null).displayName()).hasSize(200);
		rejected(() -> cohort("x".repeat(201), null), ProblemType.VALIDATION_ERROR);
		rejected(() -> cohort("- _ -", null), ProblemType.VALIDATION_ERROR);
	}

	@Test
	void las_fechas_se_revisan_al_crearla() {
		assertThat(new Cohort(INGLES, TODAY, END, null, null, creator(), TODAY, CREATOR, NOW).startDate()).isEqualTo(TODAY);
		// El inicio en el pasado, posterior o igual al fin, o sin fechas.
		rejected(() -> new Cohort(INGLES, TODAY.minusDays(1), END, null, null, creator(), TODAY, CREATOR, NOW),
				ProblemType.VALIDATION_ERROR);
		rejected(() -> new Cohort(INGLES, END, START, null, null, creator(), TODAY, CREATOR, NOW), ProblemType.VALIDATION_ERROR);
		rejected(() -> new Cohort(INGLES, START, START, null, null, creator(), TODAY, CREATOR, NOW), ProblemType.VALIDATION_ERROR);
		rejected(() -> new Cohort(INGLES, null, END, null, null, creator(), TODAY, CREATOR, NOW), ProblemType.VALIDATION_ERROR);
		rejected(() -> new Cohort(INGLES, START, null, null, null, creator(), TODAY, CREATOR, NOW), ProblemType.VALIDATION_ERROR);
	}

	@Test
	void la_inscripcion_no_cierra_despues_del_fin_ni_antes_de_abrir() {
		assertThat(cohort(null, new EnrollmentRules(START, END, 30)).enrollmentRules())
				.isEqualTo(new EnrollmentRules(START, END, 30));
		rejected(() -> cohort(null, new EnrollmentRules(START, END.plusDays(1), null)), ProblemType.VALIDATION_ERROR);
		rejected(() -> cohort(null, new EnrollmentRules(null, END.plusDays(1), null)), ProblemType.VALIDATION_ERROR);
	}

	@Test
	void lleva_al_menos_un_docente_y_ninguno_repetido() {
		rejected(() -> new Cohort(INGLES, START, END, null, null, List.of(), TODAY, CREATOR, NOW), ProblemType.VALIDATION_ERROR);
		rejected(() -> new Cohort(INGLES, START, END, null, null, null, TODAY, CREATOR, NOW), ProblemType.VALIDATION_ERROR);
		rejected(() -> new Cohort(INGLES, START, END, null, null,
				List.of(professor(CREATOR, StaffRole.PROFESSOR), professor(CREATOR, StaffRole.GESTOR)), TODAY, CREATOR, NOW),
				ProblemType.VALIDATION_ERROR);
		List<ProfessorAssignment> many = new ArrayList<>();
		for (int i = 0; i < Cohort.MAX_PROFESSORS; i++) {
			many.add(professor(UUID.randomUUID(), StaffRole.PROFESSOR));
		}
		assertThat(new Cohort(INGLES, START, END, null, null, many, TODAY, CREATOR, NOW).professors()).hasSize(50);
		many.add(professor(UUID.randomUUID(), StaffRole.PROFESSOR));
		rejected(() -> new Cohort(INGLES, START, END, null, null, many, TODAY, CREATOR, NOW), ProblemType.VALIDATION_ERROR);
		rejected(() -> professor(null, StaffRole.PROFESSOR), ProblemType.VALIDATION_ERROR);
		rejected(() -> professor(CREATOR, null), ProblemType.VALIDATION_ERROR);
	}

	@Test
	void solo_se_avanza_de_borrador_a_activa_y_de_activa_a_archivada() {
		Cohort cohort = cohort(null, null);
		rejected(() -> cohort.archive(CREATOR, NOW), ProblemType.CONFLICT);

		cohort.activate("ABCDEFGHJK", CREATOR, NOW);
		assertThat(cohort.status()).isEqualTo(CohortStatus.ACTIVE);
		assertThat(cohort.invitationCode()).isEqualTo("ABCDEFGHJK");
		assertThat(cohort.holdsInvitationCode()).isTrue();
		rejected(() -> cohort.activate("OTRO", CREATOR, NOW), ProblemType.CONFLICT);

		cohort.archive(CREATOR, NOW);
		assertThat(cohort.status()).isEqualTo(CohortStatus.ARCHIVED);
		// El código queda escrito, pero libre para otra cohorte.
		assertThat(cohort.invitationCode()).isEqualTo("ABCDEFGHJK");
		assertThat(cohort.holdsInvitationCode()).isFalse();
		rejected(() -> cohort.archive(CREATOR, NOW), ProblemType.CONFLICT);
		rejected(() -> cohort.activate("OTRO", CREATOR, NOW), ProblemType.CONFLICT);
	}

	/** Revisión de courses, H1: un borrador no se activa sobre una materia desactivada. */
	@Test
	void no_se_activa_si_su_materia_esta_desactivada() {
		CourseBase quimica = new CourseBase("Química", null, null, null, CREATOR, NOW);
		Cohort cohort = new Cohort(quimica, START, END, null, null, creator(), TODAY, CREATOR, NOW);
		quimica.deactivate(CREATOR, NOW);

		rejected(() -> cohort.activate("ABCDEFGHJK", CREATOR, NOW), ProblemType.CONFLICT);
		assertThat(cohort.status()).isEqualTo(CohortStatus.DRAFT);
		assertThat(cohort.invitationCode()).isNull();

		quimica.activate(CREATOR, NOW);
		cohort.activate("ABCDEFGHJK", CREATOR, NOW);
		assertThat(cohort.status()).isEqualTo(CohortStatus.ACTIVE);
	}

	@Test
	void un_codigo_propio_puesto_en_borrador_se_conserva_al_activar() {
		Cohort cohort = cohort(null, null);
		cohort.changeInvitationCode("INGLES-2027", CREATOR, NOW);

		cohort.activate("GENERADO23", CREATOR, NOW);

		assertThat(cohort.invitationCode()).isEqualTo("INGLES-2027");
	}

	@Test
	void una_archivada_no_se_cambia() {
		Cohort cohort = cohort(null, null);
		cohort.activate("ABCDEFGHJK", CREATOR, NOW);
		cohort.archive(CREATOR, NOW);

		rejected(() -> cohort.edit(START, END, "Otro", null, CREATOR, NOW), ProblemType.CONFLICT);
		rejected(() -> cohort.changeInvitationCode("OTRO", CREATOR, NOW), ProblemType.CONFLICT);
		rejected(() -> cohort.assign(professor(UUID.randomUUID(), StaffRole.PROFESSOR), CREATOR, NOW), ProblemType.CONFLICT);
		rejected(() -> cohort.changeRole(CREATOR, StaffRole.GESTOR, CREATOR, NOW), ProblemType.CONFLICT);
		rejected(() -> cohort.unassign(CREATOR, CREATOR, NOW), ProblemType.CONFLICT);
	}

	@Test
	void editarla_revisa_las_fechas_pero_acepta_un_inicio_que_ya_paso() {
		Cohort cohort = cohort(null, null);

		cohort.edit(TODAY.minusMonths(1), END, "Nuevo nombre", new EnrollmentRules(null, END, 10), CREATOR, NOW);

		assertThat(cohort.startDate()).isEqualTo(TODAY.minusMonths(1));
		assertThat(cohort.name()).isEqualTo("Nuevo nombre");
		assertThat(cohort.enrollmentRules().maxStudents()).isEqualTo(10);
		rejected(() -> cohort.edit(END, START, null, null, CREATOR, NOW), ProblemType.VALIDATION_ERROR);
		rejected(() -> cohort.edit(START, END, null, new EnrollmentRules(null, END.plusDays(1), null), CREATOR, NOW),
				ProblemType.VALIDATION_ERROR);
	}

	@Test
	void la_baja_la_saca_de_circulacion_en_cualquier_estado() {
		Cohort cohort = cohort(null, null);
		cohort.activate("ABCDEFGHJK", CREATOR, NOW);

		cohort.delete(CREATOR, NOW);

		assertThat(cohort.isActive()).isFalse();
		assertThat(cohort.holdsInvitationCode()).isFalse();
	}

	@Test
	void los_docentes_no_se_repiten_y_el_ultimo_no_se_quita() {
		Cohort cohort = cohort(null, null);
		UUID other = UUID.randomUUID();

		cohort.assign(professor(other, StaffRole.PROFESSOR_READ_ONLY), CREATOR, NOW);
		rejected(() -> cohort.assign(professor(other, StaffRole.GESTOR), CREATOR, NOW), ProblemType.CONFLICT);
		cohort.changeRole(other, StaffRole.GESTOR, CREATOR, NOW);
		assertThat(cohort.roleOf(other)).contains(StaffRole.GESTOR);
		rejected(() -> cohort.changeRole(UUID.randomUUID(), StaffRole.GESTOR, CREATOR, NOW), ProblemType.NOT_FOUND);
		rejected(() -> cohort.changeRole(other, null, CREATOR, NOW), ProblemType.VALIDATION_ERROR);

		cohort.unassign(CREATOR, CREATOR, NOW);
		assertThat(cohort.roleOf(CREATOR)).isEmpty();
		rejected(() -> cohort.unassign(other, CREATOR, NOW), ProblemType.CONFLICT);
		rejected(() -> cohort.unassign(UUID.randomUUID(), CREATOR, NOW), ProblemType.NOT_FOUND);
		assertThat(cohort.professors()).hasSize(1);
	}

	/** Como el sistema viejo ({@code ensureAnotherResponsible}): siempre queda un gestor o docente con escritura. */
	@Test
	void el_ultimo_con_escritura_no_pasa_a_solo_lectura_ni_se_quita() {
		Cohort cohort = cohort(null, null);
		UUID lector = UUID.randomUUID();
		cohort.assign(professor(lector, StaffRole.PROFESSOR_READ_ONLY), CREATOR, NOW);

		rejected(() -> cohort.changeRole(CREATOR, StaffRole.PROFESSOR_READ_ONLY, CREATOR, NOW), ProblemType.CONFLICT);
		rejected(() -> cohort.unassign(CREATOR, CREATOR, NOW), ProblemType.CONFLICT);
		assertThat(cohort.roleOf(CREATOR)).contains(StaffRole.PROFESSOR);
		// Entre gestor y docente sí: los dos escriben.
		cohort.changeRole(CREATOR, StaffRole.GESTOR, CREATOR, NOW);
		// El de solo lectura se quita siempre que no sea el único.
		cohort.unassign(lector, CREATOR, NOW);

		// Con otro que escribe, el primero puede pasar a solo lectura o irse.
		UUID otro = UUID.randomUUID();
		cohort.assign(professor(otro, StaffRole.PROFESSOR), CREATOR, NOW);
		cohort.changeRole(CREATOR, StaffRole.PROFESSOR_READ_ONLY, CREATOR, NOW);
		assertThat(cohort.roleOf(CREATOR)).contains(StaffRole.PROFESSOR_READ_ONLY);
		rejected(() -> cohort.changeRole(otro, StaffRole.PROFESSOR_READ_ONLY, CREATOR, NOW), ProblemType.CONFLICT);
		rejected(() -> cohort.unassign(otro, CREATOR, NOW), ProblemType.CONFLICT);
		cohort.unassign(CREATOR, CREATOR, NOW);
		assertThat(cohort.professors()).extracting(CohortProfessor::accountId).containsExactly(otro);
	}

	@Test
	void no_pasa_de_cincuenta_docentes_tampoco_de_a_uno() {
		List<ProfessorAssignment> many = new ArrayList<>();
		for (int i = 0; i < Cohort.MAX_PROFESSORS; i++) {
			many.add(professor(UUID.randomUUID(), StaffRole.PROFESSOR));
		}
		Cohort cohort = new Cohort(INGLES, START, END, null, null, many, TODAY, CREATOR, NOW);

		rejected(() -> cohort.assign(professor(UUID.randomUUID(), StaffRole.PROFESSOR), CREATOR, NOW),
				ProblemType.VALIDATION_ERROR);
	}

	private static Cohort cohort(String displayName, EnrollmentRules rules) {
		return new Cohort(INGLES, START, END, displayName, rules, creator(), TODAY, CREATOR, NOW);
	}

	private static List<ProfessorAssignment> creator() {
		return List.of(professor(CREATOR, StaffRole.PROFESSOR));
	}

	private static ProfessorAssignment professor(UUID accountId, StaffRole role) {
		return new ProfessorAssignment(accountId, role);
	}

	private static void rejected(ThrowingCallable call, ProblemType type) {
		assertThatThrownBy(call).isInstanceOfSatisfying(ProblemException.class, e -> assertThat(e.type()).isEqualTo(type));
	}
}
