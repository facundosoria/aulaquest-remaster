package com.aulaquest.platform.spi.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Quien tiene los términos vencidos puede usar este endpoint solo para un intento propio que sigue abierto. La
 * anotación sola no exime: se le pregunta a {@link OpenAttempts}. La lista de dónde está la fija un test.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AllowedForOpenAttempt {

	/** El nombre del dato de la ruta que trae el id del intento. */
	String value();
}
