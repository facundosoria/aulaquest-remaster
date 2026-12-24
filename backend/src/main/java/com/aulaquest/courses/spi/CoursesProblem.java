package com.aulaquest.courses.spi;

import com.aulaquest.platform.spi.error.ProblemKind;

/** Los errores propios de {@code courses}. */
public enum CoursesProblem implements ProblemKind {

	/** El archivo no entra en lo que le queda a la cohorte. */
	STORAGE_QUOTA_EXCEEDED("storage-quota-exceeded", 409, "La cohorte no tiene más espacio");

	private final String code;
	private final int status;
	private final String title;

	CoursesProblem(String code, int status, String title) {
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
