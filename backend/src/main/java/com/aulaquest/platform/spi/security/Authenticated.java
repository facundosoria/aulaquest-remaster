package com.aulaquest.platform.spi.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Cualquier usuario con sesión puede llamar a este endpoint, sin un permiso en particular.
 *
 * <p>Todo endpoint lleva exactamente una de {@link PublicEndpoint}, {@link Authenticated} o
 * {@link RequirePermission}: sin ninguna, el build falla y el pedido se rechaza.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Authenticated {
}
