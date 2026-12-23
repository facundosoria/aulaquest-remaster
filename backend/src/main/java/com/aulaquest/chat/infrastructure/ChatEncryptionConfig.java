package com.aulaquest.chat.infrastructure;

import java.util.Set;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Arma el cifrado del chat: sin una clave que sirva, la aplicación no arranca. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ChatEncryptionProperties.class)
class ChatEncryptionConfig {

	/** Los únicos perfiles de desarrollo. */
	private static final Set<String> DEVELOPMENT = Set.of("local", "test");

	@Bean
	AesGcmMessageSeal chatMessageSeal(ChatEncryptionProperties properties, Environment environment) {
		// Solo en desarrollo valen la clave de desarrollo y los textos guardados antes del cifrado.
		return AesGcmMessageSeal.of(properties.keys(), properties.activeKey(), isDevelopment(environment));
	}

	/** Hay algún perfil activo y todos son de desarrollo: con {@code prod} o cualquier otro al lado, no. */
	private static boolean isDevelopment(Environment environment) {
		String[] active = environment.getActiveProfiles();
		return active.length > 0 && DEVELOPMENT.containsAll(Set.of(active));
	}
}
