package com.aulaquest.market.infrastructure;

import java.util.Optional;

import com.aulaquest.courses.spi.StaffRole;
import com.aulaquest.market.domain.MarketAccess;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * La tabla "Quién puede qué" de la spec, con los permisos reales que {@link MarketPermissionGrants} da a cada
 * rol y el papel en la cohorte que da {@code courses}.
 */
class MarketAccessTest {

	private static final MarketPermissionGrants GRANTS = new MarketPermissionGrants();

	@Test
	void las_plantillas_las_ven_administrador_gestor_y_docente_y_no_el_alumno() {
		assertThat(MarketAccess.canSeeTemplates(GRANTS.forRole("ADMIN"))).isTrue();
		assertThat(MarketAccess.canSeeTemplates(GRANTS.forRole("GESTOR"))).isTrue();
		assertThat(MarketAccess.canSeeTemplates(GRANTS.forRole("PROFESSOR"))).isTrue();
		assertThat(MarketAccess.canSeeTemplates(GRANTS.forRole("STUDENT"))).isFalse();
	}

	@Test
	void las_ofertas_las_ve_cualquier_papel_tambien_solo_lectura_y_el_administrador_en_cualquiera() {
		for (StaffRole papel : StaffRole.values()) {
			assertThat(acceso("PROFESSOR", papel, false).canSeeOffers()).as(papel.name()).isTrue();
			assertThat(acceso("GESTOR", papel, false).canSeeOffers()).as(papel.name()).isTrue();
		}
		assertThat(acceso("ADMIN", null, false).canSeeOffers()).isTrue();
		assertThat(acceso("PROFESSOR", null, false).canSeeOffers()).isFalse();
		assertThat(acceso("GESTOR", null, false).canSeeOffers()).isFalse();
		assertThat(acceso("STUDENT", null, true).canSeeOffers()).isFalse();
	}

	@Test
	void publican_y_editan_el_papel_de_gestor_o_docente_y_el_administrador_sin_papel() {
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR, false).canWriteOffers()).isTrue();
		assertThat(acceso("PROFESSOR", StaffRole.GESTOR, false).canWriteOffers()).isTrue();
		assertThat(acceso("GESTOR", StaffRole.GESTOR, false).canWriteOffers()).isTrue();
		assertThat(acceso("ADMIN", null, false).canWriteOffers()).isTrue();

		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR_READ_ONLY, false).canWriteOffers()).isFalse();
		assertThat(acceso("PROFESSOR", null, false).canWriteOffers()).isFalse();
		assertThat(acceso("GESTOR", null, false).canWriteOffers()).isFalse();
		assertThat(acceso("STUDENT", null, true).canWriteOffers()).isFalse();
	}

	@Test
	void la_tienda_la_ven_el_alumno_validado_y_el_administrador_y_no_el_docente_ni_el_gestor() {
		assertThat(acceso("STUDENT", null, true).canSeeStore()).isTrue();
		assertThat(acceso("ADMIN", null, false).canSeeStore()).isTrue();
		assertThat(acceso("STUDENT", null, false).canSeeStore()).isFalse();
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR, false).canSeeStore()).isFalse();
		assertThat(acceso("GESTOR", StaffRole.GESTOR, false).canSeeStore()).isFalse();
		assertThat(acceso("GESTOR", null, false).canSeeStore()).isFalse();
	}

	@Test
	void compra_solo_el_alumno_validado_aunque_el_permiso_lo_tengan_administrador_y_gestor() {
		assertThat(acceso("STUDENT", null, true).canPurchase()).isTrue();
		assertThat(acceso("STUDENT", null, false).canPurchase()).isFalse();
		assertThat(acceso("ADMIN", null, false).canPurchase()).isFalse();
		assertThat(acceso("GESTOR", StaffRole.GESTOR, false).canPurchase()).isFalse();
		assertThat(acceso("PROFESSOR", StaffRole.PROFESSOR, true).canPurchase()).isFalse();
	}

	@Test
	void las_compras_propias_las_ve_el_alumno() {
		assertThat(MarketAccess.canSeeOwnOrders(GRANTS.forRole("STUDENT"))).isTrue();
		assertThat(MarketAccess.canSeeOwnOrders(GRANTS.forRole("ADMIN"))).isFalse();
		assertThat(MarketAccess.canSeeOwnOrders(GRANTS.forRole("GESTOR"))).isFalse();
		assertThat(MarketAccess.canSeeOwnOrders(GRANTS.forRole("PROFESSOR"))).isFalse();
	}

	private static MarketAccess acceso(String rol, StaffRole papel, boolean cursa) {
		return new MarketAccess(Optional.ofNullable(papel), cursa, GRANTS.forRole(rol));
	}
}
