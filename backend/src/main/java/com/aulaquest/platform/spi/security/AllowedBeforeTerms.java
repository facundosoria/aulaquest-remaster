package com.aulaquest.platform.spi.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Este endpoint lo puede usar también quien tiene los términos vencidos sin aceptar. Los demás le responden 403
 * {@code terms-not-accepted}. Es la salida de quien quedó frenado: se suma a {@link Authenticated} o a
 * {@link RequirePermission}, y la lista de dónde está la fija un test.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AllowedBeforeTerms {
}
