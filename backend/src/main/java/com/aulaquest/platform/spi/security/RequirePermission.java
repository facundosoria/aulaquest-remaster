package com.aulaquest.platform.spi.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Solo un usuario con este permiso puede llamar a este endpoint.
 *
 * <p>Todo endpoint lleva exactamente una de {@link PublicEndpoint}, {@link Authenticated} o
 * {@link RequirePermission}: sin ninguna, el build falla y el pedido se rechaza.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequirePermission {

	/** {@code modulo.entidad.accion}, por ejemplo {@code identity.accounts.read}. */
	String value();
}
