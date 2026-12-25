package com.aulaquest.identity.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param enforced si se exige aceptar los términos; apagada, se activa sin aceptar y lo publicado y aceptado queda
 */
@ConfigurationProperties("aulaquest.identity.terms")
public record TermsSettings(@DefaultValue("true") boolean enforced) {
}
