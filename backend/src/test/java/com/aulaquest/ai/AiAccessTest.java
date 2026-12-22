package com.aulaquest.ai;

import static com.aulaquest.ai.domain.AiAccess.SETTINGS_MANAGE;
import static com.aulaquest.ai.domain.AiAccess.TUTOR_USE;
import static com.aulaquest.ai.domain.AiAccess.USAGE_READ;
import static org.assertj.core.api.Assertions.assertThat;

import com.aulaquest.ai.domain.AiAccess;
import org.junit.jupiter.api.Test;

/** La tabla "Quién puede qué" de la spec, rol por rol. */
class AiAccessTest {

	@Test
	void el_administrador_maneja_los_ajustes_y_el_consumo_y_el_alumno_el_tutor() {
		assertThat(AiAccess.permissionsOf("ADMIN")).containsExactlyInAnyOrder(SETTINGS_MANAGE, USAGE_READ);
		assertThat(AiAccess.permissionsOf("GESTOR")).isEmpty();
		assertThat(AiAccess.permissionsOf("PROFESSOR")).isEmpty();
		assertThat(AiAccess.permissionsOf("STUDENT")).containsExactly(TUTOR_USE);
		assertThat(AiAccess.permissionsOf("otro")).isEmpty();
	}
}
