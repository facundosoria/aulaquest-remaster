package com.aulaquest.identity.domain;

import java.time.Duration;

/** Cuántas veces se puede intentar cada cosa antes de quedar frenado. Son los valores del sistema viejo. */
public enum AttemptLimit {

	/**
	 * Entrar. El que se pasa queda bloqueado, cada vez por más tiempo; al bloquear, la cuenta de
	 * intentos vuelve a cero: después del bloqueo hay cinco más.
	 */
	LOGIN(5, Duration.ofMinutes(15), true),
	/**
	 * Códigos del segundo factor enviados, para que quien robó una clave no inunde el buzón del
	 * dueño. Este y el que sigue son un cupo simple: el que se pasa espera a que termine la ventana.
	 */
	SECOND_FACTOR_CODE(5, Duration.ofMinutes(15), false),
	/**
	 * Códigos equivocados de una cuenta, como en el sistema viejo: cinco por hora, sumando todos sus
	 * desafíos. Gastados, cada desafío nuevo aguanta un solo error. Sin esto, cada login traía cinco
	 * errores nuevos. Se cuenta por cuenta, no por email: el desafío ya sabe de quién es.
	 */
	SECOND_FACTOR_FAILURE(4, Duration.ofHours(1), false),
	/** Pedidos de recuperación de clave, también los de una cuenta pendiente, que reciben su invitación. */
	PASSWORD_RESET(3, Duration.ofMinutes(15), false),
	/** Pedidos de acceso con el código de un curso. Se cuenta por correo, esté o no en una lista. */
	REGISTRATION(3, Duration.ofMinutes(15), false),
	/** Enlaces nuevos que salen porque la persona se registra. Por cuenta, aparte de {@link #INVITATION_RESEND}. */
	REGISTRATION_RESEND(3, Duration.ofMinutes(15), false),
	/** Reenvíos de la invitación, a mano o pedidos por otro módulo ({@code StudentInvitations}). Se cuenta por cuenta. */
	INVITATION_RESEND(3, Duration.ofMinutes(15), false),
	/**
	 * La clave que se vuelve a pedir, con la sesión abierta, antes de algo que no se deshace: quien robó una sesión
	 * no la puede adivinar probando. Se cuenta por la cuenta que la escribe.
	 */
	REAUTHENTICATION(5, Duration.ofMinutes(15), false);

	/** El primer bloqueo dura esto, y cada uno el doble que el anterior... */
	static final Duration FIRST_LOCK = Duration.ofSeconds(30);
	/** ...hasta este tope. */
	static final Duration LONGEST_LOCK = Duration.ofMinutes(15);
	/** Pasado este tiempo desde el último bloqueo, el siguiente vuelve a ser el primero. */
	public static final Duration STRIKES_FORGOTTEN_AFTER = Duration.ofHours(24);

	private final int max;
	private final Duration window;
	private final boolean progressiveLock;

	AttemptLimit(int max, Duration window, boolean progressiveLock) {
		this.max = max;
		this.window = window;
		this.progressiveLock = progressiveLock;
	}

	int max() {
		return max;
	}

	Duration window() {
		return window;
	}

	boolean progressiveLock() {
		return progressiveLock;
	}
}
