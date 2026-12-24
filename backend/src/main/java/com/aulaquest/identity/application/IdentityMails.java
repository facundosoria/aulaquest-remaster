package com.aulaquest.identity.application;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.LoginChallenge;
import com.aulaquest.identity.domain.OneTimeToken;
import com.aulaquest.platform.spi.mail.Mail;

/** El texto de los correos de identity. Texto plano: las plantillas con diseño llegan con notifications. */
final class IdentityMails {

	private IdentityMails() {
	}

	static Mail loginCode(Account account, String code) {
		return new Mail(account.email(), "Tu código para entrar a AulaQuest", """
				Hola %s:

				Tu código para entrar a AulaQuest es %s

				Vale %d minutos y sirve una sola vez. Si no estabas entrando, alguien más conoce tu \
				contraseña: cambiala.
				""".formatted(account.firstNames(), code, LoginChallenge.CODE_TTL.toMinutes()));
	}

	static Mail passwordReset(Account account, String link) {
		return new Mail(account.email(), "Elegí una contraseña nueva para AulaQuest", """
				Hola %s:

				Para elegir una contraseña nueva entrá a este enlace:

				%s

				Vale 15 minutos y sirve una sola vez. Si no lo pediste, no hace falta que hagas nada: \
				tu contraseña sigue siendo la misma.
				""".formatted(account.firstNames(), link));
	}

	static Mail invitation(Account account, String organizationName, String link) {
		return new Mail(account.email(), "Activá tu cuenta de AulaQuest", """
				Hola %s:

				Te crearon una cuenta en %s. Para activarla y elegir tu contraseña entrá a este enlace:

				%s

				Vale %d días y sirve una sola vez. Si no esperabas este correo, no hace falta que hagas nada.
				""".formatted(account.firstNames(), organizationName, link,
				OneTimeToken.Purpose.ACTIVATION.ttl().toDays()));
	}

	static Mail accessRecovered(String to, Account recovered) {
		return new Mail(to, "Se recuperó el acceso de un administrador de AulaQuest", """
				Se recuperó el acceso de la cuenta de administrador de %s %s: cambiaron su correo o su contraseña \
				con un código emitido desde el servidor, y se cerraron sus sesiones. Si no lo esperabas, avisá ya a \
				quien opera la instalación.
				""".formatted(recovered.firstNames(), recovered.lastNames()));
	}

	static Mail passwordChanged(Account account) {
		return new Mail(account.email(), "Cambió tu contraseña de AulaQuest", """
				Hola %s:

				La contraseña de tu cuenta de AulaQuest acaba de cambiar y se cerraron todas tus \
				sesiones. Si no fuiste vos, pedí una contraseña nueva desde la pantalla de entrada y \
				avisale a quien administra tu organización.
				""".formatted(account.firstNames()));
	}
}
