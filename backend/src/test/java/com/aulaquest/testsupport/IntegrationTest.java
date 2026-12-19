package com.aulaquest.testsupport;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * La única configuración de test de integración: la aplicación completa sobre HTTP real, contra el
 * PostgreSQL de la corrida.
 *
 * <p>Todos los {@code *IT} llevan esta anotación y nada que cambie el contexto ({@code @MockitoBean},
 * {@code @TestPropertySource}, {@code @Import}, otro perfil): así Spring arranca una sola vez por
 * corrida. Lo vigila {@code SpringContextBudgetTest}.
 *
 * <p>No hay limpieza de datos entre tests: cada test crea su propia organización.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@AutoConfigureRestTestClient
@Import(PostgresTestConfiguration.class)
public @interface IntegrationTest {
}
