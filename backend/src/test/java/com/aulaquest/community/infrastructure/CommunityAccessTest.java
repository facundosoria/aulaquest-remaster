package com.aulaquest.community.infrastructure;

import java.util.UUID;

import com.aulaquest.community.domain.CommunityRole;
import com.aulaquest.community.domain.CommunityStanding;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La tabla "Quién puede qué" de la spec, con los permisos reales que {@link CommunityPermissionGrants} da a cada
 * rol y el papel que {@code CommunityAccess} les da en la cohorte.
 */
class CommunityAccessTest {

	private static final CommunityPermissionGrants GRANTS = new CommunityPermissionGrants();

	@Test
	void cualquier_miembro_lee_y_publica_tambien_el_docente_de_solo_lectura() {
		for (String rol : new String[] {"STUDENT", "PROFESSOR", "GESTOR", "ADMIN"}) {
			for (CommunityRole papel : CommunityRole.values()) {
				assertThat(standing(rol, papel).canRead()).as(rol + "/" + papel).isTrue();
				assertThat(standing(rol, papel).canPost()).as(rol + "/" + papel).isTrue();
			}
		}
		assertThat(new CommunityStanding(CommunityRole.MEMBER, false, GRANTS.forRole("DESCONOCIDO")).canRead()).isFalse();
		assertThat(new CommunityStanding(CommunityRole.MEMBER, false, GRANTS.forRole("DESCONOCIDO")).canPost()).isFalse();
	}

	@Test
	void moderan_y_arman_foros_el_gestor_y_el_docente_con_papel_y_el_administrador_y_el_gestor_de_la_organizacion() {
		assertThat(standing("PROFESSOR", CommunityRole.MODERATOR).canModerate()).isTrue();
		assertThat(standing("PROFESSOR", CommunityRole.MODERATOR).canManageForums()).isTrue();
		assertThat(standing("GESTOR", CommunityRole.MODERATOR).canModerate()).isTrue();
		assertThat(standing("GESTOR", CommunityRole.MODERATOR).canManageForums()).isTrue();
		assertThat(standing("ADMIN", CommunityRole.MODERATOR).canModerate()).isTrue();
		assertThat(standing("ADMIN", CommunityRole.MODERATOR).canManageForums()).isTrue();
	}

	@Test
	void el_alumno_y_el_docente_de_solo_lectura_no_moderan_ni_arman_foros_aunque_el_rol_lo_permita() {
		for (String rol : new String[] {"STUDENT", "PROFESSOR", "GESTOR", "ADMIN"}) {
			assertThat(standing(rol, CommunityRole.MEMBER).canModerate()).as(rol).isFalse();
			assertThat(standing(rol, CommunityRole.MEMBER).canManageForums()).as(rol).isFalse();
			assertThat(standing(rol, CommunityRole.READ_ONLY_STAFF).canModerate()).as(rol).isFalse();
			assertThat(standing(rol, CommunityRole.READ_ONLY_STAFF).canManageForums()).as(rol).isFalse();
		}
		// Un alumno no recibe el permiso aunque se le diera el papel de moderador.
		assertThat(standing("STUDENT", CommunityRole.MODERATOR).canModerate()).isFalse();
		assertThat(standing("STUDENT", CommunityRole.MODERATOR).canManageForums()).isFalse();
	}

	@Test
	void el_registro_de_moderacion_lo_ven_quien_modera_y_el_docente_de_solo_lectura_y_no_el_alumno() {
		assertThat(standing("PROFESSOR", CommunityRole.MODERATOR).canViewModeration()).isTrue();
		assertThat(standing("PROFESSOR", CommunityRole.READ_ONLY_STAFF).canViewModeration()).isTrue();
		assertThat(standing("ADMIN", CommunityRole.MODERATOR).canViewModeration()).isTrue();
		assertThat(standing("STUDENT", CommunityRole.MEMBER).canViewModeration()).isFalse();
		assertThat(standing("STUDENT", CommunityRole.MODERATOR).canViewModeration()).isFalse();
	}

	@Test
	void lo_oculto_lo_ve_solo_quien_modera() {
		assertThat(standing("PROFESSOR", CommunityRole.MODERATOR).seesHidden()).isTrue();
		assertThat(standing("PROFESSOR", CommunityRole.READ_ONLY_STAFF).seesHidden()).isFalse();
		assertThat(standing("STUDENT", CommunityRole.MEMBER).seesHidden()).isFalse();
	}

	@Test
	void entrar_como_personal_a_cualquier_cohorte_es_del_administrador_y_el_gestor() {
		assertThat(GRANTS.forRole("ADMIN")).contains("community.cohorts.oversee");
		assertThat(GRANTS.forRole("GESTOR")).contains("community.cohorts.oversee");
		assertThat(GRANTS.forRole("PROFESSOR")).doesNotContain("community.cohorts.oversee");
		assertThat(GRANTS.forRole("STUDENT")).doesNotContain("community.cohorts.oversee");
	}

	@Test
	void el_alumno_tiene_solo_leer_y_escribir() {
		assertThat(GRANTS.forRole("STUDENT")).containsExactlyInAnyOrder("community.posts.read", "community.posts.write");
	}

	private static CommunityStanding standing(String rol, CommunityRole papel) {
		return new CommunityStanding(papel, false, GRANTS.forRole(rol));
	}

	@Test
	void lo_borrado_no_lo_ve_nadie_y_lo_oculto_solo_quien_modera_y_su_autor() {
		UUID autor = UUID.randomUUID();
		UUID otro = UUID.randomUUID();
		CommunityStanding alumno = standing("STUDENT", CommunityRole.MEMBER);
		CommunityStanding moderador = standing("PROFESSOR", CommunityRole.MODERATOR);
		CommunityStanding soloLectura = standing("PROFESSOR", CommunityRole.READ_ONLY_STAFF);

		for (CommunityStanding quien : new CommunityStanding[] {alumno, moderador, soloLectura}) {
			assertThat(quien.canSee(autor, autor, false, true)).isFalse();
			assertThat(quien.canSee(autor, autor, true, true)).isFalse();
			assertThat(quien.canSee(otro, autor, false, false)).isTrue();
		}
		assertThat(alumno.canSee(otro, autor, true, false)).isFalse();
		assertThat(soloLectura.canSee(otro, autor, true, false)).isFalse();
		assertThat(alumno.canSee(autor, autor, true, false)).isTrue();
		assertThat(moderador.canSee(otro, autor, true, false)).isTrue();
	}
}
