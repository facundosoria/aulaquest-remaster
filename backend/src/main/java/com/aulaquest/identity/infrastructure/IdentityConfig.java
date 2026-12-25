package com.aulaquest.identity.infrastructure;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import com.aulaquest.identity.application.IdentitySettings;
import com.aulaquest.identity.application.RegistrationService;
import com.aulaquest.identity.application.TermsSettings;
import com.aulaquest.identity.domain.KeyedHasher;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({ IdentitySettings.class, TermsSettings.class })
public class IdentityConfig {

	/** La clave sale del secreto de la instalación, que ya es obligatorio (ver {@link JwtAccessTokens}). */
	@Bean
	KeyedHasher keyedHasher(IdentitySettings settings) {
		if (settings.jwt().secret() == null || settings.jwt().secret().isBlank()) {
			throw new IllegalStateException("Falta aulaquest.identity.jwt.secret.");
		}
		return KeyedHasher.derivedFrom(settings.jwt().secret());
	}

	/** La cola del registro con código: un solo hilo y, con {@code QUEUE_SIZE} esperando, lo que llega se descarta. */
	@Bean(name = RegistrationService.QUEUE, destroyMethod = "shutdown")
	ExecutorService registrationQueue() {
		return new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
				new ArrayBlockingQueue<>(RegistrationService.QUEUE_SIZE));
	}
}
