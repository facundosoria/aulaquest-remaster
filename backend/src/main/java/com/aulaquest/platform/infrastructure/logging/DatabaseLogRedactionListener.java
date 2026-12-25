package com.aulaquest.platform.infrastructure.logging;

import java.util.List;

import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;

/**
 * Pone {@link DatabaseLogRedaction} siempre, salvo que {@code local} sea el único perfil activo, apenas está configurado el log y antes de que
 * arranque nada que use la base (también las migraciones). Se declara en {@code META-INF/spring.factories}.
 */
public class DatabaseLogRedactionListener implements ApplicationListener<ApplicationEnvironmentPreparedEvent>, Ordered {

	@Override
	public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
		if (applies(event.getEnvironment())) {
			DatabaseLogRedaction.install();
		}
	}

	static boolean applies(Environment environment) {
		return !List.of("local").equals(List.of(environment.getActiveProfiles()));
	}

	/** Después del de Spring Boot que configura el log: ese, al hacerlo, borra los filtros. */
	@Override
	public int getOrder() {
		return Ordered.LOWEST_PRECEDENCE;
	}
}
