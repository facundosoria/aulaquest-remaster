package com.aulaquest.architecture;

import com.aulaquest.platform.api.error.GlobalExceptionHandler;
import com.aulaquest.testsupport.SourceTree;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.architecture.probes.CodeExecutionProbes;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import static org.assertj.core.api.Assertions.assertThat;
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

	/**
	 * El código de los alumnos corre solo en el worker de {@code grading}, en un contenedor aparte
	 * (spec de {@code grading}, criterio 19): el monolito no lanza procesos, no habla con Docker, y
	 * tampoco compila ni evalúa código dentro de la JVM. La regla mira las llamadas, las referencias
	 * a método y las dependencias; lo que se arma por reflexión con un nombre en un texto no lo ve.
	 */
	@ArchTest
	static final ArchRule el_backend_no_ejecuta_codigo =
			noClasses().should().dependOnClassesThat(lanzanProcesosOContenedores())
					.orShould().accessTargetWhere(esRuntimeExec())
					.because("el código de los alumnos corre en el worker de grading, nunca en el monolito");

	private static DescribedPredicate<JavaClass> lanzanProcesosOContenedores() {
		return DescribedPredicate.describe("lanzan procesos o contenedores, o compilan o evalúan código", clase -> {
			String nombre = clase.getName();
			return nombre.equals("java.lang.ProcessBuilder") || nombre.startsWith("java.lang.ProcessBuilder$")
					|| enElPaquete(nombre, "com.github.dockerjava") || enElPaquete(nombre, "org.testcontainers")
					|| enElPaquete(nombre, "javax.tools") || enElPaquete(nombre, "javax.script")
					|| enElPaquete(nombre, "jdk.jshell");
		});
	}

	private static boolean enElPaquete(String clase, String paquete) {
		return clase.startsWith(paquete + ".");
	}

	private static DescribedPredicate<JavaAccess<?>> esRuntimeExec() {
		return DescribedPredicate.describe("Runtime.exec, con cualquier sobrecarga",
				acceso -> acceso.getTarget().getOwner().isEquivalentTo(Runtime.class)
						&& acceso.getTarget().getName().equals("exec"));
	}

	/**
	 * Prueba de la regla, no del código (como {@code DataOwnershipRulesTest}): cada forma de ejecutar
	 * código que está en {@link CodeExecutionProbes} tiene que romperla.
	 */
	@ParameterizedTest
	@ValueSource(classes = {
			CodeExecutionProbes.ConProcessBuilder.class,
			CodeExecutionProbes.ConProcessBuilderEnTuberia.class,
			CodeExecutionProbes.ConRuntimeExecDeUnTexto.class,
			CodeExecutionProbes.ConRuntimeExecDeUnaLista.class,
			CodeExecutionProbes.ConRuntimeExecConEntornoYCarpeta.class,
			CodeExecutionProbes.ConRuntimeExecEnUnaLambda.class,
			CodeExecutionProbes.ConReferenciaDeMetodoARuntimeExec.class,
			CodeExecutionProbes.ConDockerJava.class,
			CodeExecutionProbes.ConTestcontainers.class,
			CodeExecutionProbes.ConCompiladorEnLaJvm.class,
			CodeExecutionProbes.ConMotorDeScripts.class,
	})
	void cada_forma_de_ejecutar_codigo_rompe_la_regla(Class<?> probe) {
		JavaClasses classes = new ClassFileImporter().importClasses(probe);

		assertThat(el_backend_no_ejecuta_codigo.evaluate(classes).hasViolation()).isTrue();
	}

	/** Sin esto el test de arriba pasaría también con una regla que lo rechaza todo. */
	@Test
	void el_codigo_que_no_ejecuta_nada_no_la_rompe() {
		JavaClasses classes = new ClassFileImporter().importClasses(SourceTree.class);

		assertThat(el_backend_no_ejecuta_codigo.evaluate(classes).hasViolation()).isFalse();
	}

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
