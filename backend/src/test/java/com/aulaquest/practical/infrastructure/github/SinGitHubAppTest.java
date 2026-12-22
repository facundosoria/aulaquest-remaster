package com.aulaquest.practical.infrastructure.github;

import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.practical.application.GitConnectionService;
import com.aulaquest.practical.domain.port.GitHost;
import com.aulaquest.practical.spi.PracticalProblem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Criterio 6: sin la App, pedir la conexión es 503 {@code git-not-configured}, antes de tocar la base. Va acá porque
 * la configuración de los tests de integración tiene la App puesta, y es una sola.
 */
class SinGitHubAppTest {

	@Test
	void sin_la_app_pedir_la_conexion_es_503_sin_tocar_la_base() {
		GitHost sinApp = new GitHubGitHost(GitHubSettings.of(GitHubDePrueba.leer(Map.of())), Clock.systemUTC());
		GitConnectionService conexiones = new GitConnectionService(sinApp, null, null, null, null, null, null,
				Clock.systemUTC(), null);
		AuthenticatedUser admin = new AuthenticatedUser(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
				"ADMIN", Set.of(), false);

		assertThatThrownBy(() -> conexiones.requestConnection(admin)).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(PracticalProblem.GIT_NOT_CONFIGURED));
	}
}
