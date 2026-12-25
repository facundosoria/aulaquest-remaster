package com.aulaquest.platform.spi.files;

import com.aulaquest.platform.spi.error.ProblemKind;

/** Los errores de archivos, de cualquier módulo que los guarde. */
public enum FileProblem implements ProblemKind {

	/** El archivo no es de un tipo permitido, o lo que trae no es lo que dice su extensión. */
	FILE_TYPE_NOT_ALLOWED("file-type-not-allowed", 400, "Tipo de archivo no permitido"),
	/** No hay carpeta de archivos, no se llega a ella, le falta lugar o no está lo que se pide. */
	FILES_UNAVAILABLE("files-unavailable", 503, "Archivos no disponibles"),
	/** Ya hay tantas subidas o bajadas como se admiten. Lleva {@code retryAfterSeconds}. */
	FILES_BUSY("files-busy", 503, "Demasiadas transferencias a la vez");

	private final String code;
	private final int status;
	private final String title;

	FileProblem(String code, int status, String title) {
		this.code = code;
		this.status = status;
		this.title = title;
	}

	@Override
	public String code() {
		return code;
	}

	@Override
	public int status() {
		return status;
	}

	@Override
	public String title() {
		return title;
	}
}
