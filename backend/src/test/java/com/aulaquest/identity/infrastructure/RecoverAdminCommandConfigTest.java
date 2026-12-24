package com.aulaquest.identity.infrastructure;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.SimpleCommandLinePropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

class RecoverAdminCommandConfigTest {

	private final ApplicationContextRunner context = new ApplicationContextRunner()
			.withUserConfiguration(RecoverAdminCommandConfig.class);

	@Test
	void solo_la_linea_de_comandos_lo_activa_y_no_abre_el_puerto() {
		context.run(started -> assertThat(started).doesNotHaveBean(ApplicationRunner.class));
		context.withPropertyValues(RecoverAdminCommand.PREFIX + "organization=escuela")
				.run(started -> assertThat(started).doesNotHaveBean(ApplicationRunner.class));
		context.withInitializer(started -> started.getEnvironment().getPropertySources().replace(
				StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
				new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
						Map.of("AULAQUEST_IDENTITY_RECOVERADMIN_ORGANIZATION", "escuela"))))
				.run(started -> assertThat(started).doesNotHaveBean(ApplicationRunner.class));
		context.withInitializer(started -> started.getEnvironment().getPropertySources().addFirst(
				new SimpleCommandLinePropertySource("--" + RecoverAdminCommand.PREFIX + "organization=escuela")))
				.run(started -> assertThat(started).hasSingleBean(ApplicationRunner.class)
						.hasSingleBean(FirstAdminCommandConfig.NoHttpPort.class));
	}
}
