package com.aulaquest.economy.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.economy.domain.EconomyAccess;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La tabla "Quién puede qué" de la spec, con los permisos reales que {@link EconomyPermissionGrants} da a
 * cada rol y el papel en la cohorte que da {@code courses}.
 */
class EconomyAccessTest {

	private static final EconomyPermissionGrants GRANTS = new EconomyPermissionGrants();
	private static final UUID YO = UUID.randomUUID();
	private static final UUID OTRO = UUID.randomUUID();

	@Test
	void solo_el_alumno_tiene_cuenta_propia() {
		assertThat(EconomyAccess.canSeeOwn(GRANTS.forRole("STUDENT"))).isTrue();
		for (String rol : new String[] {"ADMIN", "GESTOR", "PROFESSOR"}) {
			assertThat(EconomyAccess.canSeeOwn(GRANTS.forRole(rol))).as(rol).isFalse();
		}
	}

	@Test
	void las_cuentas_de_la_cohorte_las_ve_cualquier_papel_o_el_administrador() {
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR).canSeeAccounts()).isTrue();
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY).canSeeAccounts()).isTrue();
		assertThat(acceso("PROFESSOR", StaffRole.GESTOR).canSeeAccounts()).isTrue();
		assertThat(acceso("GESTOR", StaffRole.GESTOR).canSeeAccounts()).isTrue();
		assertThat(acceso("ADMIN", null).canSeeAccounts()).isTrue();

		assertThat(acceso("PROFESSOR", null).canSeeAccounts()).isFalse();
		assertThat(acceso("GESTOR", null).canSeeAccounts()).isFalse();
		assertThat(acceso("STUDENT", null).canSeeAccounts()).isFalse();
	}

	@Test
	void los_movimientos_y_el_inventario_de_un_alumno_solo_el_administrador() {
		assertThat(acceso("ADMIN", null).canSeeStudentDetail()).isTrue();
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR).canSeeStudentDetail()).isFalse();
		assertThat(acceso("GESTOR", StaffRole.GESTOR).canSeeStudentDetail()).isFalse();
		assertThat(acceso("STUDENT", null).canSeeStudentDetail()).isFalse();
	}

	@Test
	void ajusta_el_docente_con_escritura_en_la_cohorte_o_el_administrador() {
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR).canGrant()).isTrue();
		assertThat(acceso("PROFESSOR", StaffRole.GESTOR).canGrant()).isTrue();
		assertThat(acceso("ADMIN", null).canGrant()).isTrue();

		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY).canGrant()).isFalse();
		assertThat(acceso("PROFESSOR", null).canGrant()).isFalse();
		assertThat(acceso("GESTOR", StaffRole.GESTOR).canGrant()).isFalse();
		assertThat(acceso("STUDENT", null).canGrant()).isFalse();
	}

	@Test
	void anula_quien_hizo_el_ajuste_o_el_administrador() {
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR).canVoid(YO, YO)).isTrue();
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR).canVoid(OTRO, YO)).isFalse();
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY).canVoid(YO, YO)).isFalse();
		assertThat(acceso("ADMIN", null).canVoid(OTRO, YO)).isTrue();
	}

	private static EconomyAccess acceso(String rol, StaffRole papel) {
		return new EconomyAccess(Optional.ofNullable(papel), GRANTS.forRole(rol));
	}
}
