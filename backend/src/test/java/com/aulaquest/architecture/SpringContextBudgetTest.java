package com.aulaquest.architecture;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.aulaquest.testsupport.SourceTree;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.platform.commons.annotation.Testable;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.stereotype.Component;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.BootstrapUtils;
import org.springframework.test.context.BootstrapWith;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.MergedContextConfiguration;
import org.springframework.test.context.TestContextAnnotationUtils;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cuida lo que más pesa en el tiempo de la suite: cuántas veces arranca Spring.
 *
 * <p>Spring reutiliza un contexto entre clases de test solo si su configuración es idéntica. Acá se
 * calcula esa configuración para cada clase de test, sin arrancar nada, y se cuentan las distintas.
 */
class SpringContextBudgetTest {

	/**
	 * Arranques de Spring por corrida completa. Hoy alcanza con la configuración de
	 * {@code @IntegrationTest}; subirlo es una decisión explícita, no un efecto de agregar un test.
	 */
	private static final int MAX_CONTEXT_CONFIGURATIONS = 1;

	private static final JavaClasses TESTS = new ClassFileImporter()
			.withImportOption(ImportOption.Predefined.ONLY_INCLUDE_TESTS)
			.importPackages(SourceTree.ROOT_PACKAGE);

	@Test
	void las_configuraciones_de_contexto_distintas_no_crecen() {
		Map<MergedContextConfiguration, List<String>> testsByConfiguration = new LinkedHashMap<>();
		for (JavaClass imported : TESTS) {
			Class<?> type = imported.reflect();
			if (isSpringTest(type)) {
				MergedContextConfiguration configuration =
						BootstrapUtils.resolveTestContextBootstrapper(type).buildMergedContextConfiguration();
				testsByConfiguration.computeIfAbsent(configuration, key -> new ArrayList<>()).add(type.getName());
			}
		}

		assertThat(testsByConfiguration.values())
				.as("Cada grupo de clases es un arranque de Spring. Para volver al presupuesto, usar "
						+ "@IntegrationTest sin @MockitoBean, @TestPropertySource, @Import ni otro perfil.")
				.hasSizeLessThanOrEqualTo(MAX_CONTEXT_CONFIGURATIONS);
	}

	@Test
	void nadie_usa_DirtiesContext() {
		noClasses().should().beAnnotatedWith(DirtiesContext.class)
				.orShould().beMetaAnnotatedWith(DirtiesContext.class)
				.because("tira el contexto y obliga a arrancar Spring de nuevo; el test crea sus propios datos")
				.check(TESTS);
		noMethods().should().beAnnotatedWith(DirtiesContext.class)
				.orShould().beMetaAnnotatedWith(DirtiesContext.class)
				.check(TESTS);
	}

	/**
	 * El escaneo de componentes ve las fuentes de test: un controller de sonda suelto entraría al contexto
	 * de todos los tests de integración. Spring Boot solo deja afuera lo anidado en una clase de test.
	 */
	@Test
	void los_beans_de_prueba_van_anidados_en_su_clase_de_test() {
		classes().that().areMetaAnnotatedWith(Component.class).and().areNotAnnotatedWith(TestConfiguration.class)
				.should(beNestedInATestClass())
				.allowEmptyShould(true)
				.check(TESTS);
	}

	private static ArchCondition<JavaClass> beNestedInATestClass() {
		return new ArchCondition<>("estar anidada en una clase de test") {
			@Override
			public void check(JavaClass type, ConditionEvents events) {
				boolean nested = type.getEnclosingClass()
						.map(enclosing -> enclosing.getMethods().stream()
								.anyMatch(method -> method.isMetaAnnotatedWith(Testable.class)))
						.orElse(false);
				if (!nested) {
					events.add(SimpleConditionEvent.violated(type, type.getName() + " declara un bean fuera de una clase de test"));
				}
			}
		};
	}

	private static boolean isSpringTest(Class<?> type) {
		boolean testClass = !type.isAnnotation() && !type.isInterface() && !Modifier.isAbstract(type.getModifiers())
				&& (type.getEnclosingClass() == null || type.isAnnotationPresent(Nested.class));
		return testClass && (TestContextAnnotationUtils.hasAnnotation(type, BootstrapWith.class)
				|| TestContextAnnotationUtils.hasAnnotation(type, ContextConfiguration.class));
	}
}
