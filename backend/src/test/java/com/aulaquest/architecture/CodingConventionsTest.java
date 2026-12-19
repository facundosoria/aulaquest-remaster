package com.aulaquest.architecture;

import com.aulaquest.platform.api.error.GlobalExceptionHandler;
import com.aulaquest.testsupport.SourceTree;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

/** Qué va en cada paquete, y el manejo único de errores. */
@AnalyzeClasses(packages = SourceTree.ROOT_PACKAGE, importOptions = ImportOption.DoNotIncludeTests.class)
class CodingConventionsTest {

	private static final String ROOT = SourceTree.ROOT_PACKAGE;
	private static final String ERROR_HANDLING = ROOT + ".platform.api.error..";

	@ArchTest
	static final ArchRule controllers_solo_en_api =
			classes().that().areAnnotatedWith(RestController.class).or().areAnnotatedWith(Controller.class)
					.should().resideInAPackage(ROOT + ".*.api..");

	@ArchTest
	static final ArchRule entities_solo_en_domain =
			classes().that().areAnnotatedWith(Entity.class)
					.should().resideInAPackage(ROOT + ".*.domain..")
					.allowEmptyShould(true);

	@ArchTest
	static final ArchRule repositorios_solo_en_infrastructure =
			classes().that().areAssignableTo(org.springframework.data.repository.Repository.class)
					.or().areAnnotatedWith(org.springframework.stereotype.Repository.class)
					.should().resideInAPackage(ROOT + ".*.infrastructure..")
					.allowEmptyShould(true);

	@ArchTest
	static final ArchRule servicios_solo_en_application =
			classes().that().areAnnotatedWith(Service.class)
					.should().resideInAPackage(ROOT + ".*.application..");

	@ArchTest
	static final ArchRule configuracion_solo_en_infrastructure =
			classes().that().areAnnotatedWith(Configuration.class)
					.should().resideInAPackage(ROOT + ".*.infrastructure..");

	@ArchTest
	static final ArchRule las_entities_no_salen_del_modulo =
			noClasses().that().resideInAnyPackage(ROOT + ".*.api..", ROOT + ".*.spi..")
					.should().dependOnClassesThat().areAnnotatedWith(Entity.class)
					.because("hacia el cliente salen DTO y hacia otros módulos, records del spi");

	@ArchTest
	static final ArchRule sin_inyeccion_por_campo =
			noFields().should().beAnnotatedWith(Autowired.class)
					.because("las dependencias van por constructor");

	@ArchTest
	static final ArchRule un_solo_manejador_de_errores =
			classes().that().areAnnotatedWith(RestControllerAdvice.class).or().areAnnotatedWith(ControllerAdvice.class)
					.should().be(GlobalExceptionHandler.class)
					.because("un módulo rechaza una operación lanzando ProblemException con un tipo del catálogo");

	@ArchTest
	static final ArchRule las_excepciones_se_traducen_en_un_solo_lugar =
			methods().that().areAnnotatedWith(ExceptionHandler.class)
					.should().beDeclaredIn(GlobalExceptionHandler.class);

	@ArchTest
	static final ArchRule nadie_mas_arma_respuestas_de_error =
			noClasses().that().resideOutsideOfPackage(ERROR_HANDLING)
					.should().dependOnClassesThat().haveFullyQualifiedName("org.springframework.http.ProblemDetail")
					.orShould().dependOnClassesThat().areAssignableTo(org.springframework.web.ErrorResponse.class)
					.because("ResponseStatusException y ProblemDetail a mano saltean el catálogo de tipos");

	@ArchTest
	static final ArchRule todo_endpoint_declara_quien_puede_llamarlo =
			methods().that().areMetaAnnotatedWith(RequestMapping.class)
					.should(declararSuAcceso())
					.because("un endpoint nace cerrado: se abre a propósito, con @PublicEndpoint, @Authenticated "
							+ "o @RequirePermission");

	@ArchTest
	static final ArchRule los_endpoints_son_metodos_de_un_controller =
			noClasses().should().dependOnClassesThat().resideInAPackage("org.springframework.web.servlet.function..")
					.because("un endpoint armado con RouterFunction no lleva anotación de acceso y nadie le "
							+ "miraría el permiso");

	private static ArchCondition<JavaMethod> declararSuAcceso() {
		return new ArchCondition<>("llevar exactamente una de @PublicEndpoint, @Authenticated o @RequirePermission") {
			@Override
			public void check(JavaMethod endpoint, ConditionEvents events) {
				long declaradas = java.util.stream.Stream.of(PublicEndpoint.class, Authenticated.class, RequirePermission.class)
						.filter(endpoint::isAnnotatedWith).count();
				if (declaradas != 1) {
					events.add(SimpleConditionEvent.violated(endpoint, endpoint.getFullName()
							+ (declaradas == 0 ? " no declara quién puede llamarlo" : " declara más de un acceso")));
				}
			}
		};
	}
}
