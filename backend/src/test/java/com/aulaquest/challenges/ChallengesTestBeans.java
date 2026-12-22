package com.aulaquest.challenges;

import com.aulaquest.challenges.spi.ChallengeContent;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/** Los beans de prueba de {@code challenges}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class ChallengesTestBeans {

	/**
	 * El contenido de prueba de {@code challenges}: teórico, {@code @Primary}, programable por desafío; lo
	 * que nadie programó va al contenido real.
	 */
	@Bean
	@Primary
	DesafiosIT.Contenido contenidoDePrueba(ObjectProvider<ChallengeContent> todos) {
		return new DesafiosIT.Contenido(todos);
	}

	/**
	 * El contenido de prueba de tipo práctico: {@code @Primary} (le gana al de {@code practical} cuando exista),
	 * programable por desafío como el teórico; lo que nadie programó va al contenido real.
	 */
	@Bean
	@Primary
	ContenidoPractico contenidoPracticoDePrueba(ObjectProvider<ChallengeContent> todos) {
		return new ContenidoPractico(todos);
	}

	/** Registra los eventos de {@code challenges} que llegan después del commit. */
	@Bean
	DesafiosIT.Oyente oyenteDeDesafios() {
		return new DesafiosIT.Oyente();
	}

	/**
	 * La condición de apertura de prueba de {@code challenges}: deja abrir todo lo que nadie programó.
	 */
	@Bean
	CondicionAperturaIT.Condicion condicionDeApertura(JdbcTemplate jdbc) {
		return new CondicionAperturaIT.Condicion(jdbc);
	}
}
