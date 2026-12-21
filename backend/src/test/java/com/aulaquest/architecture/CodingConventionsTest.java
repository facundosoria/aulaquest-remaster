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
import com.tngtech.archunit.core.domain.ReferencedClassObject;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import java.lang.invoke.MethodHandles;
import java.util.Set;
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
	 * (spec de {@code grading}, criterio 19). La regla prohíbe en {@code backend/src/main}: lanzar
	 * procesos ({@code ProcessBuilder}, {@code Runtime.exec}, el servlet CGI de Tomcat,
	 * {@code Desktop}), hablar con Docker por su cliente (docker-java, Testcontainers) o por su socket
	 * ({@code UnixDomainSocketAddress}), compilar o evaluar código dentro de la JVM
	 * ({@code javax.tools}, {@code javax.script}, {@code jdk.jshell}, SpEL), y cargar código nativo
	 * ({@code System.load}, {@code System.loadLibrary}) o clases armadas con bytes o bajadas de una URL
	 * ({@code defineClass}, {@code URLClassLoader}). De {@code Runtime} solo se usan
	 * {@code getRuntime}, {@code availableProcessors}, {@code freeMemory}, {@code totalMemory},
	 * {@code maxMemory} y {@code version}, y {@code Runtime.class} no se usa. Mira las llamadas, las
	 * referencias a método, los objetos de clase y las dependencias.
	 *
	 * <p>Huecos conocidos, que no se ven sin correr el código: lo que se arma por reflexión o con
	 * {@code MethodHandles} sin nombrar el tipo en el código (su nombre en un texto,
	 * {@code Class.forName("java.lang.ProcessBuilder")}, o el {@code getClass()} de un objeto, que el
	 * compilador escribe como {@code Object.getClass}); una expresión SpEL que evalúa Spring desde un
	 * texto de una anotación ({@code @Value("#{…}")}, {@code @PreAuthorize}, la condición de
	 * {@code @EventListener}) o de la configuración; hablarle a Docker por TCP o por la tubería de
	 * Windows, que es un cliente HTTP o un archivo con la dirección en un texto; y una biblioteca que
	 * compila o evalúa código y que hoy no está en el classpath (Groovy, GraalJS, …), que hay que sumar
	 * a la regla si entra. Los dos primeros están escritos en {@link CodeExecutionProbes}
	 * ({@code Hueco…}).
	 */
	@ArchTest
	static final ArchRule el_backend_no_ejecuta_codigo =
			noClasses().should().dependOnClassesThat(lanzanProcesosOContenedores())
					.orShould().accessTargetWhere(esRuntimeExec())
					.orShould().accessTargetWhere(usaDeRuntimeLoQueNoEstaEnLaLista())
					.orShould().accessTargetWhere(cargaCodigoNativoOClases())
					.orShould(usarRuntimeComoObjetoDeClase())
					.because("el código de los alumnos corre en el worker de grading, nunca en el monolito");

	private static DescribedPredicate<JavaClass> lanzanProcesosOContenedores() {
		return DescribedPredicate.describe("lanzan procesos o contenedores, o compilan o evalúan código", clase -> {
			String nombre = clase.getName();
			return nombre.equals("java.lang.ProcessBuilder") || nombre.startsWith("java.lang.ProcessBuilder$")
					|| enElPaquete(nombre, "com.github.dockerjava") || enElPaquete(nombre, "org.testcontainers")
					|| enElPaquete(nombre, "javax.tools") || enElPaquete(nombre, "javax.script")
					|| enElPaquete(nombre, "jdk.jshell")
					|| esLaClaseOUnaInterna(nombre, "org.apache.catalina.servlets.CGIServlet")
					|| esLaClaseOUnaInterna(nombre, "java.net.UnixDomainSocketAddress")
					|| esLaClaseOUnaInterna(nombre, "java.awt.Desktop")
					|| esLaClaseOUnaInterna(nombre, "java.net.URLClassLoader")
					|| enElPaquete(nombre, "org.springframework.expression");
		});
	}

	private static boolean enElPaquete(String clase, String paquete) {
		return clase.startsWith(paquete + ".");
	}

	private static boolean esLaClaseOUnaInterna(String clase, String nombre) {
		return clase.equals(nombre) || clase.startsWith(nombre + "$");
	}

	private static DescribedPredicate<JavaAccess<?>> esRuntimeExec() {
		return DescribedPredicate.describe("Runtime.exec, con cualquier sobrecarga",
				acceso -> acceso.getTarget().getOwner().isEquivalentTo(Runtime.class)
						&& acceso.getTarget().getName().equals("exec"));
	}

	/** Lo único que se usa de {@code Runtime}: cuántos procesadores y cuánta memoria hay, y la versión. */
	private static final Set<String> DE_RUNTIME_SE_PUEDE = Set.of("getRuntime", "availableProcessors", "freeMemory",
			"totalMemory", "maxMemory", "version");

	private static DescribedPredicate<JavaAccess<?>> usaDeRuntimeLoQueNoEstaEnLaLista() {
		return DescribedPredicate.describe("de Runtime, algo fuera de " + DE_RUNTIME_SE_PUEDE,
				acceso -> acceso.getTarget().getOwner().isEquivalentTo(Runtime.class)
						&& !DE_RUNTIME_SE_PUEDE.contains(acceso.getTarget().getName()));
	}

	private static DescribedPredicate<JavaAccess<?>> cargaCodigoNativoOClases() {
		return DescribedPredicate.describe("System.load, System.loadLibrary o defineClass", acceso -> {
			JavaClass duenio = acceso.getTarget().getOwner();
			String metodo = acceso.getTarget().getName();
			return (duenio.isEquivalentTo(System.class) && (metodo.equals("load") || metodo.equals("loadLibrary")))
					|| (duenio.isEquivalentTo(MethodHandles.Lookup.class) && metodo.startsWith("define"))
					|| (duenio.isAssignableTo(ClassLoader.class) && metodo.startsWith("define"));
		});
	}

	/** {@code Runtime.class}: el punto de partida de la reflexión y de {@code MethodHandles} sobre Runtime. */
	private static ArchCondition<JavaClass> usarRuntimeComoObjetoDeClase() {
		return new ArchCondition<>("usar Runtime.class") {
			@Override
			public void check(JavaClass clase, ConditionEvents events) {
				for (ReferencedClassObject objeto : clase.getReferencedClassObjects()) {
					if (objeto.getRawType().isEquivalentTo(Runtime.class)) {
						events.add(SimpleConditionEvent.satisfied(objeto, clase.getName() + " usa Runtime.class en "
								+ objeto.getSourceCodeLocation()));
					}
				}
			}
		};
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
			CodeExecutionProbes.ConServletCgiDeTomcat.class,
			CodeExecutionProbes.ConElSocketDeDocker.class,
			CodeExecutionProbes.ConMethodHandlesSobreRuntime.class,
			CodeExecutionProbes.ConReflexionSobreRuntime.class,
			CodeExecutionProbes.ConSpel.class,
			CodeExecutionProbes.ConSystemLoad.class,
			CodeExecutionProbes.ConSystemLoadLibrary.class,
			CodeExecutionProbes.ConLoadLibraryDeRuntime.class,
			CodeExecutionProbes.ConLookupDefineClass.class,
			CodeExecutionProbes.ConLookupDefineHiddenClass.class,
			CodeExecutionProbes.ConClassLoaderPropio.class,
			CodeExecutionProbes.ConUrlClassLoader.class,
			CodeExecutionProbes.ConElEscritorio.class,
	})
	void cada_forma_de_ejecutar_codigo_rompe_la_regla(Class<?> probe) {
		JavaClasses classes = new ClassFileImporter().importClasses(probe);

		assertThat(el_backend_no_ejecuta_codigo.evaluate(classes).hasViolation()).isTrue();
	}

	/**
	 * Los huecos que declara el javadoc de la regla, escritos: si uno empieza a romperla, el hueco se
	 * cerró y hay que sacarlo del javadoc, de {@code grading/plan.md}, del mapa
	 * ({@code correccion-automatica.md}) y de {@code grading/tareas.md}.
	 */
	@ParameterizedTest
	@ValueSource(classes = {
			CodeExecutionProbes.HuecoForNameDeUnTexto.class,
			CodeExecutionProbes.HuecoGetClassDeRuntime.class,
			CodeExecutionProbes.HuecoSpelEnUnaAnotacion.class,
	})
	void los_huecos_declarados_no_la_rompen(Class<?> probe) {
		JavaClasses classes = new ClassFileImporter().importClasses(probe);

		assertThat(el_backend_no_ejecuta_codigo.evaluate(classes).hasViolation()).isFalse();
	}

	/** Sin esto el test de arriba pasaría también con una regla que lo rechaza todo. */
	@Test
	void el_codigo_que_no_ejecuta_nada_no_la_rompe() {
		JavaClasses classes = new ClassFileImporter().importClasses(SourceTree.class,
				CodeExecutionProbes.SinEjecutarNada.class);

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
