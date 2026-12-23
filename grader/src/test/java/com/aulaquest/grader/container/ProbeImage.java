package com.aulaquest.grader.container;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/** Baja la imagen de sondeo si falta: el worker no baja imágenes, y el orden de las clases cambia en cada máquina. */
public final class ProbeImage implements BeforeAllCallback {

	@Override
	public void beforeAll(ExtensionContext context) throws Exception {
		TrabajosHostilesIT.connect();
		TrabajosHostilesIT.disconnect();
	}
}
