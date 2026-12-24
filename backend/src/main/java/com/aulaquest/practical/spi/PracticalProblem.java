package com.aulaquest.practical.spi;

import com.aulaquest.platform.spi.error.ProblemKind;

/** Los errores de {@code practical} ({@code docs/specs/practical/plan.md}, "Errores"). */
public enum PracticalProblem implements ProblemKind {

	/** La GitHub App no está configurada en la instalación. */
	GIT_NOT_CONFIGURED("git-not-configured", 503, "Git sin configurar"),
	/** La organización no tiene una conexión activa. */
	GIT_NOT_CONNECTED("git-not-connected", 409, "GitHub sin conectar"),
	/** Conectar otra cuenta de GitHub con contenido práctico ya creado. */
	GIT_ACCOUNT_MISMATCH("git-account-mismatch", 409, "Es otra cuenta de GitHub"),
	/** GitHub no responde, tarda de más o responde 5xx. Sin detalle. */
	GIT_UNAVAILABLE("git-unavailable", 502, "GitHub no está disponible"),
	/** La verificación de la plantilla falla; el detalle trae el motivo. */
	CONTENT_INVALID("content-invalid", 409, "La plantilla no sirve"),
	/** Guardar sobre un commit que no es el último. */
	WORKSPACE_CONFLICT("workspace-conflict", 409, "El repositorio cambió"),
	/** Otro pedido está creando el repositorio. */
	WORKSPACE_PROVISIONING("workspace-provisioning", 409, "El repositorio se está creando"),
	/** Se pasó el cupo de guardados de la hora. */
	WORKSPACE_BUSY("workspace-busy", 429, "Demasiados guardados"),
	/** Se pasó el cupo de pruebas de la solución: por hora en el desafío, o en cola en la organización. */
	REFERENCE_BUSY("reference-busy", 429, "Demasiadas pruebas de la solución");

	private final String code;
	private final int status;
	private final String title;

	PracticalProblem(String code, int status, String title) {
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
