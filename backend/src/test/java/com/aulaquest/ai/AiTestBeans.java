package com.aulaquest.ai;

import com.aulaquest.testsupport.ScriptedModelProvider;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Los beans de prueba de {@code ai}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class AiTestBeans {

	@Bean
	@Primary
	ScriptedModelProvider scriptedModelProvider() {
		return new ScriptedModelProvider();
	}
}
