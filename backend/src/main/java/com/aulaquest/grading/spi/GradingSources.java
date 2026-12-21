package com.aulaquest.grading.spi;

import java.io.IOException;
import java.io.InputStream;

/**
 * Puerto invertido: lo implementa quien encola (uno por {@code requester}) y le da al worker el código y las pruebas
 * de un trabajo. {@code grading} no los guarda: los pasa al worker en flujo y corta al pasar los 10 MiB.
 *
 * <p>Dos implementaciones con el mismo {@code requester}, o uno que no sea de 1 a 30 letras minúsculas, frenan el
 * arranque.
 */
public interface GradingSources {

	/** El nombre con el que encola ({@code practical}). */
	String requester();

	/**
	 * Abre el archivo (un tar) de una referencia que encoló este {@code requester}. Se llama <b>sin transacción</b>,
	 * en el hilo del pedido del worker y con la organización del trabajo en {@code TenantScope}. Quien llama lo
	 * cierra.
	 *
	 * @throws IOException o cualquier excepción si no se puede abrir: el worker recibe 502 y el trabajo sigue; si no
	 *         se resuelve, su lease vence y vuelve a la cola
	 */
	InputStream open(String ref) throws IOException;
}
