package com.aulaquest.ai;

import static com.aulaquest.ai.Aula.escribir;
import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.problema;
import static org.assertj.core.api.Assertions.assertThat;

import com.aulaquest.ai.domain.port.AiInstallation;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.infrastructure.provider.NoProvider;
import com.aulaquest.challenges.ContenidoPractico;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Criterio 1 por la API: en una instalación sin proveedor el alumno recibe 503 y los ajustes dicen
 * {@code none}. Que no se abre ninguna conexión lo da {@link NoProvider}, que no tiene cliente HTTP.
 */
@IntegrationTest
class SinProveedorIT {

	@Test
	void el_tutor_responde_no_disponible_y_los_ajustes_dicen_none(@Autowired ApplicationContext context,
			@Autowired AiInstallation installation, @Autowired TestOrganizations organizations,
			@Autowired AccountService accounts, @Autowired RestTestClient http, @Autowired OrgSettings settings,
			@Autowired ContenidoPractico practico) {
		Aula aula = Aula.armar(organizations, accounts, http, settings, practico);

		try (Instalada installed = new Instalada(context, new NoProvider(), installation)) {
			problema(escribir(aula.alumna(), aula.intento(), "¿Cómo empiezo?"), 503, "ai-unavailable");
			assertThat(body(aula.escuela().as(Role.ADMIN).get().uri("/api/v1/ai/settings").exchange().expectStatus()
					.isOk())).containsEntry("provider", "none");
		}
	}
}
