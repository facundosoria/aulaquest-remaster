package com.aulaquest.platform.infrastructure.files;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param dir la carpeta de los archivos; vacía, los archivos están apagados */
@ConfigurationProperties("aulaquest.files")
public record FileSettings(String dir) {
}
