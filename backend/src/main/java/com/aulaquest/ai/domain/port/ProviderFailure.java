package com.aulaquest.ai.domain.port;

import java.util.Objects;

import com.aulaquest.ai.domain.rules.FailureKind;

/**
 * La llamada al proveedor no dio una respuesta. Lleva solo la categoría: ni causa ni mensaje del proveedor, que
 * pueden traer la clave o lo que se le mandó.
 */
public class ProviderFailure extends Exception {

	private final FailureKind kind;

	public ProviderFailure(FailureKind kind) {
		super(Objects.requireNonNull(kind).name());
		this.kind = kind;
	}

	public FailureKind kind() {
		return kind;
	}
}
