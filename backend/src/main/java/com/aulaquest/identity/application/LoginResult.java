package com.aulaquest.identity.application;

/** Cómo puede terminar un login con la clave correcta. */
public sealed interface LoginResult {

	/** Ya entró. */
	record SignedIn(IssuedSession session) implements LoginResult {
	}

	/** Falta el código que se le mandó por correo. Todavía no hay sesión. */
	record CodeRequired(ChallengeView challenge) implements LoginResult {
	}
}
