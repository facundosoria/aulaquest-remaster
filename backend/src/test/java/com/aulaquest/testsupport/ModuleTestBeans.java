package com.aulaquest.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.ImportSelector;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.core.type.filter.AnnotationTypeFilter;

/**
 * Junta los beans de prueba de cada módulo: toda {@code @TestConfiguration} de {@code com.aulaquest}
 * ({@code challenges.ChallengesTestBeans}). Así un módulo suma los suyos sin tocar un archivo común.
 *
 * <p>Entran todas en el mismo contexto, siempre, aunque la corrida sea de un solo módulo: el contexto de
 * Spring sigue siendo uno. Dos beans con el mismo nombre no arrancan.
 */
class ModuleTestBeans implements ImportSelector {

	@Override
	public String[] selectImports(AnnotationMetadata importing) {
		ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
		scanner.addIncludeFilter(new AnnotationTypeFilter(TestConfiguration.class));
		return scanner.findCandidateComponents(SourceTree.ROOT_PACKAGE).stream()
				.map(found -> found.getBeanClassName())
				.filter(name -> !name.equals(importing.getClassName()))
				.sorted()
				.toArray(String[]::new);
	}
}
