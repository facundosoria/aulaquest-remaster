package com.aulaquest.chat.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Las claves del chat tal como vienen de la configuración ({@code aulaquest.chat.encryption.*}). Acá no se valida
 * nada: un error al leer las propiedades hace que Spring escriba el valor. Lo revisa {@link AesGcmMessageSeal}, con
 * errores que solo nombran la propiedad (como la GitHub App de {@code practical}).
 *
 * @param keys pares {@code id:base64} separados por coma, de 32 bytes cada uno
 * @param activeKey el id de la clave con la que se escribe
 */
@ConfigurationProperties("aulaquest.chat.encryption")
record ChatEncryptionProperties(String keys, String activeKey) {

	@Override
	public String toString() {
		return "ChatEncryptionProperties[oculto]";
	}
}
