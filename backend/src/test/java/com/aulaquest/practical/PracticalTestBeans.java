package com.aulaquest.practical;

import java.time.Clock;

import com.aulaquest.testsupport.FakeGitHub;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;

/** Los beans de prueba de {@code practical}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class PracticalTestBeans {

	@Bean
	FakeGitHub fakeGitHub(Clock clock) {
		return new FakeGitHub(clock);
	}

	/** La GitHub App de los tests: el adaptador de verdad, apuntado al GitHub de mentira. */
	@Bean
	DynamicPropertyRegistrar gitHubAppDePrueba(FakeGitHub gitHub) {
		return registry -> gitHub.properties().forEach((name, value) -> registry.add(name, () -> value));
	}
}
