package com.aulaquest.administration.spi;

import java.util.Map;

/**
 * El valor vigente de un parámetro en la organización del hilo ({@code TenantScope}): el que fijó la
 * organización o, si no fijó ninguno, el de fábrica. Se pregunta en el momento y dentro de la
 * transacción de quien llama; no hay copias ni eventos.
 */
public interface Parameters {

	/**
	 * @param key una de {@link ParameterKeys}
	 * @param type {@code Integer}, {@code Long}, {@code BigDecimal}, {@code Boolean}, {@code String},
	 *     {@code List} o {@code Map}
	 * @throws IllegalStateException si el hilo no tiene organización: nunca devuelve el de otra
	 * @throws IllegalArgumentException si la clave no existe o el valor no es de ese tipo: es un error
	 *     de programación, no del usuario
	 */
	<T> T effective(String key, Class<T> type);

	/** Los parámetros de curso con su valor vigente, por clave. Es lo que {@code courses} copia a una cohorte. */
	Map<String, Object> courseDefaults();
}
