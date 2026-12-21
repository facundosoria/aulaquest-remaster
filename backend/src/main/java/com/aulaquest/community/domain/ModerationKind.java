package com.aulaquest.community.domain;

/** Lo que registra el registro de moderación. */
public enum ModerationKind {
	HIDE,
	RESTORE,
	CLOSE,
	REOPEN,
	LOCK,
	UNLOCK,
	/** El sello docente. */
	VALIDATE,
	UNVALIDATE
}
