package com.aulaquest.notifications;

import com.aulaquest.challenges.spi.ChallengeDirectory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Los beans de prueba de {@code notifications}. Los junta {@code testsupport.ModuleTestBeans} en el único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class NotificationsTestBeans {

	/**
	 * El {@code ChallengeDirectory} de las pruebas de {@code notifications}: da lo que el test le programó y lo demás lo
	 * pregunta al real; sirve para un desafío con un título que {@code challenges} no admitiría o para uno que falla.
	 */
	@Bean
	@Primary
	AvisosIT.Directorio directorioDeDesafiosDePrueba(ObjectProvider<ChallengeDirectory> todos) {
		return new AvisosIT.Directorio(todos);
	}
}
