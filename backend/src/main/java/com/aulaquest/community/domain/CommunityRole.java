package com.aulaquest.community.domain;

/** El papel de alguien en la comunidad de una cohorte. */
public enum CommunityRole {
	/** Gestor o docente de la cohorte, o administrador o gestor de la organización: modera. */
	MODERATOR,
	/** Alumno validado de la cohorte. */
	MEMBER,
	/** Docente de solo lectura: participa y ve el registro de moderación, pero no modera. */
	READ_ONLY_STAFF
}
