package com.aulaquest.theoretical.domain;

/**
 * Los permisos de este módulo (ocho, en vez de los {@code theoretical-challenge.*} del viejo,
 * {@code reg:1400-1501}). Qué rol trae cada uno lo dice {@code TheoreticalPermissionGrants}; en qué cohorte
 * vale, el papel ({@link TheoreticalAccess}).
 */
public final class TheoreticalPermissions {

	/** Ver el banco de una cohorte donde tiene papel ({@code theoretical-challenge.item.read}). */
	public static final String QUESTIONS_READ = "theoretical.questions.read";
	/** Cargar, editar y borrar preguntas donde tiene papel de escritura ({@code item.write}). */
	public static final String QUESTIONS_WRITE = "theoretical.questions.write";
	/** Ver la composición de un desafío de una cohorte donde tiene papel ({@code content.read}). */
	public static final String COMPOSITIONS_READ = "theoretical.compositions.read";
	/** Ver cualquier composición y las respuestas de cualquier intento (el administrador). */
	public static final String COMPOSITIONS_READ_ALL = "theoretical.compositions.read-all";
	/** Componer donde tiene papel de escritura ({@code content.write}). */
	public static final String COMPOSITIONS_WRITE = "theoretical.compositions.write";
	/** Ver las respuestas de los intentos de una cohorte donde tiene papel ({@code correction.read}). */
	public static final String ATTEMPTS_READ = "theoretical.attempts.read";
	/** Corregir a mano las abiertas, donde tiene papel de escritura ({@code correction.write}, {@code reg:1443-1449}). */
	public static final String ATTEMPTS_GRADE = "theoretical.attempts.grade";
	/** Ver las preguntas de su intento, responder y ver su revisión (el alumno). */
	public static final String ATTEMPTS_SELF = "theoretical.attempts.self";

	private TheoreticalPermissions() {
	}
}
