package com.aulaquest.ai.infrastructure.config;

import java.net.URI;
import java.time.Duration;

import com.aulaquest.ai.domain.port.AiInstallation;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.infrastructure.provider.NoProvider;
import com.aulaquest.ai.infrastructure.provider.OpenAiCompatibleProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** Elige el proveedor de modelos según la configuración de la instalación. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AiProperties.class)
public class AiConfig {

	/**
	 * {@code aulaquest.ai.max-concurrent-calls} (20): cada pedido en curso ocupa un hilo de la aplicación hasta el
	 * plazo; el tope evita que una clase entera los ocupe todos. {@code aulaquest.ai.user-brake.max-failures} (5) y
	 * {@code window} (10 minutos): el freno a quien acumula pedidos que no se pueden responder.
	 */
	@Bean
	AiInstallation aiInstallation(AiProperties properties,
			@Value("${aulaquest.ai.max-concurrent-calls:20}") int maxConcurrentCalls,
			@Value("${aulaquest.ai.user-brake.max-failures:5}") int maxUserFailures,
			@Value("${aulaquest.ai.user-brake.window:PT10M}") Duration userFailureWindow) {
		return new ConfiguredInstallation(properties, maxConcurrentCalls, maxUserFailures, userFailureWindow);
	}

	/**
	 * Con {@code scripted} tampoco sale nada: el proveedor de prueba lo ponen los tests, y fuera de ellos vale lo
	 * mismo que {@code none}.
	 */
	@Bean
	ModelProvider aiModelProvider(AiProperties properties, Environment environment) {
		if (!AiProperties.OPENAI_COMPATIBLE.equals(properties.provider())) {
			return new NoProvider();
		}
		if (properties.isPlainHttp() && !environment.acceptsProfiles(Profiles.of("local | test"))) {
			throw new IllegalStateException("aulaquest.ai.base-url: http a localhost solo con el perfil local o test");
		}
		return new OpenAiCompatibleProvider(URI.create(properties.baseUrl()), properties.model(), properties.apiKey());
	}
}
