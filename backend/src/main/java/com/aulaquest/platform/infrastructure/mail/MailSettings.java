package com.aulaquest.platform.infrastructure.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param from dirección que figura como remitente de todos los correos */
@ConfigurationProperties("aulaquest.mail")
public record MailSettings(String from) {

	public MailSettings {
		if (from == null || from.isBlank()) {
			throw new IllegalArgumentException("Falta aulaquest.mail.from: el remitente de los correos.");
		}
	}
}
