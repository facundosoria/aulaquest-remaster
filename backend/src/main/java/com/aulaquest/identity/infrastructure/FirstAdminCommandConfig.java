package com.aulaquest.identity.infrastructure;

import com.aulaquest.identity.application.FirstAdminService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.server.servlet.ConfigurableServletWebServerFactory;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.CommandLinePropertySource;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * El modo comando: existe solo si {@code aulaquest.identity.first-admin.organization} viene en la línea de comandos.
 * Una variable de entorno o un archivo de configuración no lo activan: la aplicación arranca como siempre. Con él no abre el puerto HTTP, hace el alta, se cierra y termina el proceso.
 */
@Configuration(proxyBeanMethods = false)
@Conditional(FirstAdminCommandConfig.OnCommandLine.class)
class FirstAdminCommandConfig {

	@Bean
	ApplicationRunner firstAdminRunner(ObjectProvider<FirstAdminService> service,
			ConfigurableApplicationContext context) {
		return args -> {
			int code = new FirstAdminCommand(service.getObject()).execute(args, System.out);
			// Cerrar espera al envío del correo, que corre en otro hilo.
			System.exit(SpringApplication.exit(context, () -> code));
		};
	}

	/** El último en aplicarse: le gana a {@code server.port}. Así no atiende pedidos ni choca con la que está en marcha. */
	@Bean
	NoHttpPort noHttpPort() {
		return new NoHttpPort();
	}

	/** Mira solo los argumentos del proceso, no todo el {@code Environment}. */
	static class OnCommandLine implements Condition {

		@Override
		public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
			PropertySource<?> arguments = ((ConfigurableEnvironment) context.getEnvironment()).getPropertySources()
					.get(CommandLinePropertySource.COMMAND_LINE_PROPERTY_SOURCE_NAME);
			return arguments != null && arguments.containsProperty(FirstAdminCommand.PREFIX + "organization");
		}
	}

	static class NoHttpPort implements WebServerFactoryCustomizer<ConfigurableServletWebServerFactory>, Ordered {

		@Override
		public void customize(ConfigurableServletWebServerFactory factory) {
			factory.setPort(-1);
		}

		@Override
		public int getOrder() {
			return Ordered.LOWEST_PRECEDENCE;
		}
	}
}
