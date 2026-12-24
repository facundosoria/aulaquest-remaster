package com.aulaquest.platform.spi.json;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Qué decirle a quien manda medio emoji a ese endpoint, cuando el módulo tiene algo más útil que el error general. No
 * apaga el rechazo ({@link LoneSurrogate}): solo reemplaza el detalle, y entonces no se nombra el campo.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface BrokenTextMessage {

	/** Un texto fijo: nunca algo que vino del pedido. */
	String value();
}
