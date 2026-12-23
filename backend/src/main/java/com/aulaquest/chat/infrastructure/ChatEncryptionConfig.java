package com.aulaquest.chat.infrastructure;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** Arma el cifrado del chat: sin una clave que sirva, la aplicación no arranca. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ChatEncryptionProperties.class)
class ChatEncryptionConfig {

	@Bean
	AesGcmMessageSeal chatMessageSeal(ChatEncryptionProperties properties, Environment environment) {
		// Solo en desarrollo valen la clave de desarrollo y los textos guardados antes del cifrado.
		return AesGcmMessageSeal.of(properties.keys(), properties.activeKey(),
				environment.acceptsProfiles(Profiles.of("local | test")));
	}
}
