package com.aulaquest.ai.infrastructure.provider;

import java.time.Duration;

import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.ModelPrompt;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.domain.port.ProviderFailure;
import com.aulaquest.ai.domain.rules.FailureKind;

/** La instalación sin proveedor: no tiene cliente HTTP, así que no puede abrir una conexión. */
public class NoProvider implements ModelProvider {

	@Override
	public String id() {
		return "none";
	}

	@Override
	public ModelAnswer complete(ModelPrompt prompt, Duration timeout) throws ProviderFailure {
		throw new ProviderFailure(FailureKind.NOT_CONFIGURED);
	}
}
