package com.aulaquest.platform.spi.mail;

/** Cómo manda un correo cualquier módulo. */
public interface MailSender {

	/**
	 * Deja el correo para enviar y vuelve enseguida: no espera al servidor de correo ni falla si
	 * ese servidor falla. Así una operación no tarda distinto según mande o no un correo, y un
	 * correo caído no voltea un login. Quien llama no se entera de si llegó: tiene que ofrecer
	 * una forma de pedirlo de nuevo.
	 */
	void send(Mail mail);
}
