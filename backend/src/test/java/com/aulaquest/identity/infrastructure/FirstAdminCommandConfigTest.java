package com.aulaquest.identity.infrastructure;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.web.server.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.SimpleCommandLinePropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

class FirstAdminCommandConfigTest {

	private static final String PARAMETER = FirstAdminCommand.PREFIX + "organization=escuela";

	/** Como lo deja {@code SpringApplication} cuando el parámetro viene en la línea de comandos. */
	private static final ApplicationContextInitializer<ConfigurableApplicationContext> COMMAND_LINE =
			started -> started.getEnvironment().getPropertySources()
					.addFirst(new SimpleCommandLinePropertySource("--" + PARAMETER));

	private final ApplicationContextRunner context = new ApplicationContextRunner()
			.withUserConfiguration(FirstAdminCommandConfig.class);

	@Test
	void en_un_arranque_normal_el_comando_no_existe() {
		context.run(started -> assertThat(started)
				.doesNotHaveBean(ApplicationRunner.class).doesNotHaveBean(FirstAdminCommandConfig.NoHttpPort.class));
	}

	@Test
	void una_variable_de_entorno_no_lo_activa() {
		context.withInitializer(started -> started.getEnvironment().getPropertySources().replace(
				StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
				new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
						Map.of("AULAQUEST_IDENTITY_FIRSTADMIN_ORGANIZATION", "escuela"))))
				.run(started -> {
					// La variable se ve como propiedad: lo que la deja afuera es de dónde viene.
					assertThat(started.getEnvironment().getProperty(FirstAdminCommand.PREFIX + "organization"))
							.isEqualTo("escuela");
					assertThat(started).doesNotHaveBean(ApplicationRunner.class)
							.doesNotHaveBean(FirstAdminCommandConfig.NoHttpPort.class);
				});
	}

	@Test
	void un_archivo_de_configuracion_no_lo_activa() {
		context.withPropertyValues(PARAMETER).run(started -> assertThat(started)
				.doesNotHaveBean(ApplicationRunner.class).doesNotHaveBean(FirstAdminCommandConfig.NoHttpPort.class));
	}

	@Test
	void en_la_linea_de_comandos_existe() {
		context.withInitializer(COMMAND_LINE).run(started -> assertThat(started)
				.hasSingleBean(ApplicationRunner.class).hasSingleBean(FirstAdminCommandConfig.NoHttpPort.class));
	}

	/** Con un Tomcat de verdad y la configuración de Spring Boot, que aplica {@code server.port}. */
	@Test
	void con_el_comando_no_se_abre_el_puerto_aunque_se_pida_uno() {
		new WebApplicationContextRunner(AnnotationConfigServletWebServerApplicationContext::new)
				.withConfiguration(AutoConfigurations.of(TomcatServletWebServerAutoConfiguration.class))
				.withUserConfiguration(FirstAdminCommandConfig.class)
				.withInitializer(COMMAND_LINE)
				.withPropertyValues("server.port=0")
				.run(started -> assertThat(((AnnotationConfigServletWebServerApplicationContext) started
						.getSourceApplicationContext()).getWebServer().getPort()).isEqualTo(-1));
	}
}
