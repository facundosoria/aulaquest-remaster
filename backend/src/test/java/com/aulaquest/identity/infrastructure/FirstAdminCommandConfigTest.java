package com.aulaquest.identity.infrastructure;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.web.server.servlet.context.AnnotationConfigServletWebServerApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

class FirstAdminCommandConfigTest {

	private static final String COMMAND = FirstAdminCommand.PREFIX + "organization=escuela";

	private final ApplicationContextRunner context = new ApplicationContextRunner()
			.withUserConfiguration(FirstAdminCommandConfig.class);

	@Test
	void en_un_arranque_normal_el_comando_no_existe() {
		context.run(started -> assertThat(started)
				.doesNotHaveBean(ApplicationRunner.class).doesNotHaveBean(FirstAdminCommandConfig.NoHttpPort.class));
	}

	@Test
	void con_la_organizacion_existe() {
		context.withPropertyValues(COMMAND).run(started -> assertThat(started)
				.hasSingleBean(ApplicationRunner.class).hasSingleBean(FirstAdminCommandConfig.NoHttpPort.class));
	}

	/** Con un Tomcat de verdad y la configuración de Spring Boot, que aplica {@code server.port}. */
	@Test
	void con_el_comando_no_se_abre_el_puerto_aunque_se_pida_uno() {
		new WebApplicationContextRunner(AnnotationConfigServletWebServerApplicationContext::new)
				.withConfiguration(AutoConfigurations.of(TomcatServletWebServerAutoConfiguration.class))
				.withUserConfiguration(FirstAdminCommandConfig.class)
				.withPropertyValues(COMMAND, "server.port=0")
				.run(started -> assertThat(((AnnotationConfigServletWebServerApplicationContext) started
						.getSourceApplicationContext()).getWebServer().getPort()).isEqualTo(-1));
	}
}
