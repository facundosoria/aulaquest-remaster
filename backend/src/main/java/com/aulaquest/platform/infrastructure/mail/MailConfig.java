package com.aulaquest.platform.infrastructure.mail;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
@EnableConfigurationProperties(MailSettings.class)
public class MailConfig {

	/** El nombre del {@code Executor} que corre el envío inmediato. */
	static final String EXECUTOR = "mailExecutor";

	/**
	 * Un hilo virtual por envío inmediato. En los tests ({@code test}) el bean es otro, sincrónico, que declara
	 * {@code PostgresTestConfiguration}: así el correo ya salió cuando vuelve el pedido que lo causó.
	 */
	@Bean(name = EXECUTOR, destroyMethod = "close")
	@Profile("!test")
	ExecutorService mailExecutor() {
		return Executors.newVirtualThreadPerTaskExecutor();
	}
}
