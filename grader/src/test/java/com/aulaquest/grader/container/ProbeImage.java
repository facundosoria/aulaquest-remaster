package com.aulaquest.grader.container;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/** Baja la imagen de sondeo si falta: el worker no baja imágenes, y el orden de las clases cambia en cada máquina. */
public final class ProbeImage implements BeforeAllCallback {

	/**
	 * Para que las clases que usan la imagen de sondeo vayan de a una: este arranque usa los campos estáticos de
	 * {@link TrabajosHostilesIT}. Con el candado puesto en la clase, además, sus casos van uno detrás de otro.
	 */
	public static final String LOCK = "imagen-de-sondeo";

	@Override
	public void beforeAll(ExtensionContext context) throws Exception {
		TrabajosHostilesIT.connect();
		TrabajosHostilesIT.disconnect();
	}
}
