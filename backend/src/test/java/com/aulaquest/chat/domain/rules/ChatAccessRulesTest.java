package com.aulaquest.chat.domain.rules;

import com.aulaquest.chat.domain.rules.ChatAccessRules.Access;
import com.aulaquest.chat.domain.rules.ChatAccessRules.Outcome;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.StaffRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La tabla "Quién puede qué" de la spec (criterios 1 a 3, 11 a 14 y 17 en su parte pura): estado de la cohorte por
 * papel o inscripción, y el directo según la cohorte en común y el bloqueo.
 */
class ChatAccessRulesTest {

	private static final CohortStatus DRAFT = CohortStatus.DRAFT;
	private static final CohortStatus ACTIVE = CohortStatus.ACTIVE;
	private static final CohortStatus ARCHIVED = CohortStatus.ARCHIVED;

	private static Access sala(CohortStatus estado, StaffRole papel, boolean alumno, boolean admin) {
		return ChatAccessRules.cohortRoom(estado, papel, alumno, admin);
	}

	// --- la sala de la cohorte ----------------------------------------------------------------------------------------

	@Test
	void una_cohorte_que_no_existe_es_404_para_cualquiera_tambien_el_administrador() {
		assertThat(sala(null, null, false, false).outcome()).isEqualTo(Outcome.NOT_FOUND);
		assertThat(sala(null, StaffRole.PROFESSOR, false, false).outcome()).isEqualTo(Outcome.NOT_FOUND);
		assertThat(sala(null, null, true, false).outcome()).isEqualTo(Outcome.NOT_FOUND);
		assertThat(sala(null, null, false, true).outcome()).isEqualTo(Outcome.NOT_FOUND);
	}

	@Test
	void el_alumno_validado_de_una_cohorte_activa_lee_y_escribe_sin_moderar() {
		Access acceso = sala(ACTIVE, null, true, false);

		assertThat(acceso.canRead()).isTrue();
		assertThat(acceso.canWrite()).isTrue();
		assertThat(acceso.readOnlyReason()).isNull();
		assertThat(acceso.canModerate()).isFalse();
	}

	@Test
	void el_alumno_pendiente_o_retirado_es_403() {
		// Para la regla es lo mismo: courses ya dijo que no la cursa y no tiene papel.
		assertThat(sala(ACTIVE, null, false, false).outcome()).isEqualTo(Outcome.FORBIDDEN);
		assertThat(sala(ARCHIVED, null, false, false).outcome()).isEqualTo(Outcome.FORBIDDEN);
	}

	@ParameterizedTest(name = "{0} en una cohorte activa: escribe, {1} modera")
	@CsvSource({"GESTOR, true", "PROFESSOR, true", "PROFESSOR_READ_ONLY, false"})
	void el_personal_escribe_y_modera_segun_su_papel(StaffRole papel, boolean modera) {
		Access acceso = sala(ACTIVE, papel, false, false);

		assertThat(acceso.canRead()).isTrue();
		assertThat(acceso.canWrite()).isTrue();
		assertThat(acceso.canModerate()).isEqualTo(modera);
	}

	@ParameterizedTest(name = "{0} en borrador: la ve y escribe, {1} modera")
	@CsvSource({"GESTOR, true", "PROFESSOR, true", "PROFESSOR_READ_ONLY, false"})
	void en_borrador_la_ve_el_personal(StaffRole papel, boolean modera) {
		Access acceso = sala(DRAFT, papel, false, false);

		assertThat(acceso.canRead()).isTrue();
		assertThat(acceso.canWrite()).isTrue();
		assertThat(acceso.canModerate()).isEqualTo(modera);
	}

	@Test
	void en_borrador_cualquier_otra_cuenta_es_403_salvo_el_administrador() {
		assertThat(sala(DRAFT, null, false, false).outcome()).isEqualTo(Outcome.FORBIDDEN);
		assertThat(sala(DRAFT, null, true, false).outcome()).isEqualTo(Outcome.FORBIDDEN);

		Access admin = sala(DRAFT, null, false, true);
		assertThat(admin.canRead()).isTrue();
		assertThat(admin.canModerate()).isTrue();
		assertThat(admin.canWrite()).isFalse();
	}

	@ParameterizedTest(name = "archivada: {0} lee y no escribe")
	@CsvSource({"GESTOR", "PROFESSOR", "PROFESSOR_READ_ONLY"})
	void archivada_el_personal_lee_y_no_escribe(StaffRole papel) {
		Access acceso = sala(ARCHIVED, papel, false, false);

		assertThat(acceso.canRead()).isTrue();
		assertThat(acceso.canWrite()).isFalse();
		assertThat(acceso.readOnlyReason()).isEqualTo(ReadOnlyReason.COHORT_ARCHIVED);
	}

	@Test
	void archivada_el_alumno_lee_y_no_escribe() {
		Access acceso = sala(ARCHIVED, null, true, false);

		assertThat(acceso.canRead()).isTrue();
		assertThat(acceso.canWrite()).isFalse();
		assertThat(acceso.readOnlyReason()).isEqualTo(ReadOnlyReason.COHORT_ARCHIVED);
		assertThat(acceso.canModerate()).isFalse();
	}

	@ParameterizedTest(name = "el administrador sin lugar en una cohorte {0} lee y modera, no escribe")
	@CsvSource({"ACTIVE", "ARCHIVED", "DRAFT"})
	void el_administrador_sin_lugar_lee_y_modera_pero_no_escribe(CohortStatus estado) {
		Access acceso = sala(estado, null, false, true);

		assertThat(acceso.canRead()).isTrue();
		assertThat(acceso.canModerate()).isTrue();
		assertThat(acceso.canWrite()).isFalse();
		assertThat(acceso.readOnlyReason()).as("sin lugar no es una sala de solo lectura").isNull();
	}

	@Test
	void el_administrador_que_ademas_cursa_la_cohorte_escribe_como_miembro() {
		Access acceso = sala(ACTIVE, null, true, true);

		assertThat(acceso.canWrite()).isTrue();
		assertThat(acceso.canModerate()).isTrue();
	}

	@Test
	void el_docente_de_solo_lectura_que_es_administrador_modera_por_ser_administrador() {
		assertThat(sala(ACTIVE, StaffRole.PROFESSOR_READ_ONLY, false, true).canModerate()).isTrue();
	}

	// --- el directo ------------------------------------------------------------------------------------------------------

	@Test
	void un_directo_ajeno_es_404_para_cualquiera() {
		// También para el administrador: la regla no lo distingue, un directo solo se ve siendo una de las dos cuentas.
		assertThat(ChatAccessRules.direct(false, true, false).outcome()).isEqualTo(Outcome.NOT_FOUND);
		assertThat(ChatAccessRules.direct(false, false, true).outcome()).isEqualTo(Outcome.NOT_FOUND);
	}

	@Test
	void con_cohorte_activa_en_comun_y_sin_bloqueo_se_escribe() {
		Access acceso = ChatAccessRules.direct(true, true, false);

		assertThat(acceso.canRead()).isTrue();
		assertThat(acceso.canWrite()).isTrue();
		assertThat(acceso.readOnlyReason()).isNull();
		assertThat(acceso.canModerate()).isFalse();
	}

	@Test
	void sin_cohorte_activa_en_comun_se_lee_y_no_se_escribe() {
		Access acceso = ChatAccessRules.direct(true, false, false);

		assertThat(acceso.canRead()).isTrue();
		assertThat(acceso.canWrite()).isFalse();
		assertThat(acceso.readOnlyReason()).isEqualTo(ReadOnlyReason.NO_SHARED_ACTIVE_COHORT);
	}

	@Test
	void con_un_bloqueo_se_lee_y_no_se_escribe() {
		Access acceso = ChatAccessRules.direct(true, true, true);

		assertThat(acceso.canRead()).isTrue();
		assertThat(acceso.canWrite()).isFalse();
		assertThat(acceso.readOnlyReason()).isEqualTo(ReadOnlyReason.BLOCKED);
	}

	@Test
	void sin_cohorte_en_comun_y_con_bloqueo_el_motivo_no_cuenta_el_bloqueo() {
		assertThat(ChatAccessRules.direct(true, false, true).readOnlyReason())
				.isEqualTo(ReadOnlyReason.NO_SHARED_ACTIVE_COHORT);
	}

	@Test
	void nadie_modera_un_directo() {
		for (boolean comparten : new boolean[] {true, false}) {
			for (boolean bloqueo : new boolean[] {true, false}) {
				assertThat(ChatAccessRules.direct(true, comparten, bloqueo).canModerate()).isFalse();
			}
		}
	}
}
