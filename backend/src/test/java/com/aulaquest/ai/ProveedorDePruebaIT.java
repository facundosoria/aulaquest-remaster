package com.aulaquest.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.infrastructure.config.AiProperties;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.ScriptedModelProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Criterio 25: en el contexto de los tests no hay cómo llamar a un proveedor real. */
@IntegrationTest
class ProveedorDePruebaIT {

	private final ModelProvider provider;
	private final AiProperties properties;

	@Autowired
	ProveedorDePruebaIT(ModelProvider provider, AiProperties properties) {
		this.provider = provider;
		this.properties = properties;
	}

	@Test
	void el_proveedor_es_el_de_prueba_y_no_hay_clave_ni_direccion() {
		assertThat(provider).isInstanceOf(ScriptedModelProvider.class);
		assertThat(properties.provider()).isEqualTo(AiProperties.SCRIPTED);
		assertThat(properties.apiKey()).isNull();
		assertThat(properties.baseUrl()).isNull();
		assertThat(properties.model()).isNull();
		assertThat(properties.usdPer1kTokens()).isNull();
	}
}
