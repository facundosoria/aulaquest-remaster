package com.aulaquest.identity.spi;

/**
 * Lo implementa quien tiene las listas de a quiénes se espera. {@code identity} recibe el pedido público de registro
 * y lo pasa acá: no sabe de cursos.
 */
public interface StudentRegistrationSource {

	/**
	 * Alguien pide su acceso con un código y un correo. Si ese correo está en la lista de ese código, deja pedida su
	 * invitación; si no, no hace nada. No devuelve nada: quien pide no tiene que poder saberlo.
	 *
	 * <p>Se llama fuera del pedido HTTP, con la organización puesta en el hilo ({@code TenantScope}).
	 *
	 * @param invitationCode como lo escribió la persona
	 * @param email sin espacios alrededor y en minúsculas
	 */
	void request(String invitationCode, String email);
}
