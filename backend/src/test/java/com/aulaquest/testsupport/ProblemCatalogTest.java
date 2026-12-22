package com.aulaquest.testsupport;

import java.util.List;

import com.aulaquest.platform.spi.error.ProblemKind;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.util.ClassUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El catálogo de errores está repartido entre {@link ProblemType} y los enums de los módulos: acá se mira
 * entero. No va en {@code platform} para que corra también cuando el gate prueba un solo módulo
 * ({@link ModuleTestFilter}): el código repetido lo puede traer cualquiera.
 */
class ProblemCatalogTest {

	private static final List<Class<?>> KINDS = kinds();

	@Test
	void cada_modulo_declara_sus_tipos_en_un_enum_de_su_spi() {
		assertThat(KINDS).contains(ProblemType.class).allSatisfy(kind -> {
			assertThat(kind.isEnum()).as("%s: los tipos de error van en un enum", kind.getName()).isTrue();
			assertThat(kind.getPackageName()).as("%s: va en el spi de su módulo", kind.getName())
					.matches("com\\.aulaquest\\.[a-z]+\\.spi(\\..+)?");
		});
	}

	@Test
	void los_codigos_son_unicos_en_toda_la_aplicacion() {
		List<ProblemKind> all = KINDS.stream().filter(Class::isEnum)
				.flatMap(kind -> List.of(kind.getEnumConstants()).stream()).map(ProblemKind.class::cast).toList();

		assertThat(all).extracting(ProblemKind::code).doesNotHaveDuplicates()
				.allMatch(code -> code.matches("[a-z]+(-[a-z]+)*"));
		assertThat(all).allMatch(kind -> kind.status() >= 400 && kind.status() < 600);
	}

	/** Todo lo que implementa {@link ProblemKind}, también una clase anónima o anidada. */
	private static List<Class<?>> kinds() {
		ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
			@Override
			protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
				return true;
			}
		};
		scanner.addIncludeFilter(new AssignableTypeFilter(ProblemKind.class));
		return scanner.findCandidateComponents(SourceTree.ROOT_PACKAGE).stream()
				.<Class<?>>map(found -> ClassUtils.resolveClassName(found.getBeanClassName(), null))
				.filter(type -> type != ProblemKind.class)
				.toList();
	}
}
