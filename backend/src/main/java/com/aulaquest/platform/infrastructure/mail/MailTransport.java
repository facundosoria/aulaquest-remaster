package com.aulaquest.platform.infrastructure.mail;

import com.aulaquest.platform.spi.mail.Mail;

/**
 * Cómo sale un correo hacia el servidor de correo. Lo usa la bandeja de salida ({@code OutboxMailSender}) y
 * ningún otro: los módulos mandan por {@code MailSender}. En los tests la implementa {@code SentMails} y ningún
 * correo sale.
 */
public interface MailTransport {

	/**
	 * Entrega el correo al servidor y vuelve cuando lo aceptó.
	 *
	 * @throws RuntimeException si el servidor no lo acepta; quien llama lo reintenta. El mensaje de la
	 *     excepción puede traer la dirección: quien la registra no lo escribe en el log.
	 */
	void deliver(Mail mail);
}
