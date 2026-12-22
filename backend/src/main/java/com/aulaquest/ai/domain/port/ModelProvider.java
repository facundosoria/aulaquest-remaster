package com.aulaquest.ai.domain.port;

import java.time.Duration;

/** Un proveedor de modelos. Lo elige la configuración de la instalación. */
public interface ModelProvider {

	/** {@code none}, {@code openai-compatible} o, en los tests, {@code scripted}. */
	String id();

	/** Una sola llamada, sin reintentos, que no tarda más que {@code timeout}. */
	ModelAnswer complete(ModelPrompt prompt, Duration timeout) throws ProviderFailure;
}
