package com.aulaquest.architecture;

import com.aulaquest.testsupport.SourceTree;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * Reglas del monolito modular (docs/remaster/PLAN.md §5). Son lo único que impide que el monolito
 * modular termine acoplado: cuando una regla estorba, casi siempre lo que está mal es el diseño del
 * cambio.
 */
@AnalyzeClasses(packages = SourceTree.ROOT_PACKAGE, importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleArchitectureTest {

	private static final String ROOT = SourceTree.ROOT_PACKAGE;

	@ArchTest
	static final ArchRule sin_ciclos_entre_modulos =
			slices().matching(ROOT + ".(*)..").should().beFreeOfCycles()
					.because("para la dependencia que sería circular se invierte el puerto: el módulo base "
							+ "declara la interfaz en su spi y el consumidor la implementa");

	@ArchTest
	static final ArchRule un_modulo_solo_alcanza_a_otro_por_su_spi =
			classes().should(dependOnOtherModulesOnlyThroughTheirSpi())
					.because("cada módulo es dueño de su modelo y de sus tablas");

	@ArchTest
	static final ArchRule platform_no_depende_de_ningun_modulo =
			noClasses().that().resideInAPackage(ROOT + ".platform..")
					.should().dependOnClassesThat(DescribedPredicate.describe("son de otro módulo",
							target -> moduleOf(target) != null && !moduleOf(target).equals("platform")))
					.because("platform es la base: todos dependen de él");

	/** El spi no figura como origen permitido de ninguna capa: es autocontenido. */
	@ArchTest
	static final ArchRule las_capas_respetan_su_direccion =
			layeredArchitecture().consideringOnlyDependenciesInLayers().withOptionalLayers(true)
					.layer("spi").definedBy(ROOT + ".*.spi..")
					.layer("api").definedBy(ROOT + ".*.api..")
					.layer("application").definedBy(ROOT + ".*.application..")
					.layer("domain").definedBy(ROOT + ".*.domain..")
					.layer("infrastructure").definedBy(ROOT + ".*.infrastructure..")
					.whereLayer("api").mayNotBeAccessedByAnyLayer()
					.whereLayer("infrastructure").mayNotBeAccessedByAnyLayer()
					.whereLayer("application").mayOnlyBeAccessedByLayers("api", "infrastructure")
					.whereLayer("domain").mayOnlyBeAccessedByLayers("api", "application", "infrastructure");

	@ArchTest
	static final ArchRule application_y_domain_no_conocen_http =
			noClasses().that().resideInAnyPackage(ROOT + ".*.application..", ROOT + ".*.domain..")
					.should().dependOnClassesThat().resideInAnyPackage(
							"jakarta.servlet..", "org.springframework.web..", "org.springframework.http..")
					.because("una regla de negocio tiene que poder ejecutarse desde un job, un test o un "
							+ "evento, no solo desde un controller");

	private static ArchCondition<JavaClass> dependOnOtherModulesOnlyThroughTheirSpi() {
		return new ArchCondition<>("depender de otros módulos solo por su paquete spi") {
			@Override
			public void check(JavaClass source, ConditionEvents events) {
				String sourceModule = moduleOf(source);
				if (sourceModule == null) {
					return;
				}
				source.getDirectDependenciesFromSelf().forEach(dependency -> {
					JavaClass target = dependency.getTargetClass();
					String targetModule = moduleOf(target);
					if (targetModule == null || targetModule.equals(sourceModule) || isSpi(target, targetModule)) {
						return;
					}
					events.add(SimpleConditionEvent.violated(source, String.format(
							"%s alcanza internals de %s: %s -> %s. Usar %s.%s.spi o un evento posterior al commit.",
							sourceModule, targetModule, source.getName(), target.getName(), ROOT, targetModule)));
				});
			}
		};
	}

	/** El módulo de una clase, o {@code null} si no vive en uno (la clase de arranque, lo ajeno). */
	private static String moduleOf(JavaClass type) {
		String packageName = type.getPackageName();
		if (!packageName.startsWith(ROOT + ".")) {
			return null;
		}
		return packageName.substring(ROOT.length() + 1).split("\\.")[0];
	}

	private static boolean isSpi(JavaClass type, String module) {
		String spi = ROOT + "." + module + ".spi";
		return type.getPackageName().equals(spi) || type.getPackageName().startsWith(spi + ".");
	}
}
