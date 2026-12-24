package com.aulaquest.identity.infrastructure;

import com.aulaquest.identity.application.AdminRecoveryService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.CommandLinePropertySource;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** El modo comando de la recuperación, igual que el del primer administrador ({@link FirstAdminCommandConfig}). */
@Configuration(proxyBeanMethods = false)
@Conditional(RecoverAdminCommandConfig.OnCommandLine.class)
class RecoverAdminCommandConfig {

	@Bean
	ApplicationRunner recoverAdminRunner(ObjectProvider<AdminRecoveryService> service,
			ConfigurableApplicationContext context) {
		return args -> {
			int code = new RecoverAdminCommand(service.getObject()).execute(args, System.out);
			System.exit(SpringApplication.exit(context, () -> code));
		};
	}

	@Bean
	FirstAdminCommandConfig.NoHttpPort recoverAdminNoHttpPort() {
		return new FirstAdminCommandConfig.NoHttpPort();
	}

	/** Mira solo los argumentos del proceso: una variable de entorno o un archivo no lo activan. */
	static class OnCommandLine implements Condition {

		@Override
		public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
			PropertySource<?> arguments = ((ConfigurableEnvironment) context.getEnvironment()).getPropertySources()
					.get(CommandLinePropertySource.COMMAND_LINE_PROPERTY_SOURCE_NAME);
			return arguments != null && arguments.containsProperty(RecoverAdminCommand.PREFIX + "organization");
		}
	}
}
