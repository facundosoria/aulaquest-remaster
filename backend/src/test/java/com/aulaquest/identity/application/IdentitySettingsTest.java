package com.aulaquest.identity.application;

import java.io.IOException;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El segundo factor se apaga a propósito (perfil local, tests), nunca por olvido: si alguien cambia
 * el valor por defecto o lo apaga en la configuración de producción, queda apagado sin que nada lo
 * diga.
 */
class IdentitySettingsTest {

	@Test
	void sin_decir_nada_el_segundo_factor_queda_prendido() {
		Binder binder = new Binder(new MapConfigurationPropertySource(
				Map.of("aulaquest.identity.front-url", "https://aulaquest.example")));

		IdentitySettings settings = binder.bind("aulaquest.identity", Bindable.of(IdentitySettings.class)).get();

		assertThat(settings.secondFactor().emailEnabled()).isTrue();
	}

	@Test
	void la_configuracion_de_produccion_no_lo_apaga() throws IOException {
		Binder binder = new Binder(ConfigurationPropertySources.from(
				new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"))));

		IdentitySettings settings = binder.bind("aulaquest.identity", Bindable.of(IdentitySettings.class)).get();

		assertThat(settings.secondFactor().emailEnabled()).isTrue();
	}
}
