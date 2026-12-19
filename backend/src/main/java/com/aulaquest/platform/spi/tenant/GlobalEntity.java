package com.aulaquest.platform.spi.tenant;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marca una entity que no pertenece a una organización, así que no lleva {@code @TenantId} y sus
 * consultas no se filtran solas. Es la excepción: el motivo se escribe.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GlobalEntity {

	/** Por qué esta tabla no es de una organización. */
	String value();
}
