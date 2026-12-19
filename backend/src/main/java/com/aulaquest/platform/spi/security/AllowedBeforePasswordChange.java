package com.aulaquest.platform.spi.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Este endpoint lo puede usar también quien todavía tiene que cambiar su clave inicial. Los demás
 * le responden 403 hasta que la cambie. Se suma a {@link Authenticated} o a {@link RequirePermission}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AllowedBeforePasswordChange {
}
