package com.aulaquest.architecture.probes;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.SocketChannel;
import java.util.List;
import java.util.function.Function;

import javax.script.ScriptEngineManager;
import javax.tools.ToolProvider;

import com.github.dockerjava.api.DockerClient;
import org.apache.catalina.servlets.CGIServlet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.testcontainers.containers.GenericContainer;

/**
 * Código que NO se puede escribir en {@code backend/src/main}: cada clase es una forma distinta de
 * ejecutar código fuera del control del monolito (un proceso, un contenedor, o compilar y evaluar
 * código dentro de la JVM). El código de los alumnos corre solo en el worker de {@code grading}
 * (spec de {@code grading}, criterio 19). No se usan: existen para que {@code CodingConventionsTest}
 * compruebe que la regla las frena. Al final, las que empiezan con {@code Hueco} son los huecos que la
 * regla declara y no frena, y {@code SinEjecutarNada} es lo que sí se puede escribir.
 */
public final class CodeExecutionProbes {

	private CodeExecutionProbes() {
	}

	public static class ConProcessBuilder {
		Process run() throws IOException {
			return new ProcessBuilder("true").start();
		}
	}

	public static class ConProcessBuilderEnTuberia {
		Object run(List<ProcessBuilder> pasos) throws IOException {
			return ProcessBuilder.startPipeline(pasos);
		}
	}

	public static class ConRuntimeExecDeUnTexto {
		@SuppressWarnings("deprecation")
		void run() throws IOException {
			Runtime.getRuntime().exec("true");
		}
	}

	public static class ConRuntimeExecDeUnaLista {
		void run() throws IOException {
			Runtime.getRuntime().exec(new String[] {"true"});
		}
	}

	public static class ConRuntimeExecConEntornoYCarpeta {
		void run() throws IOException {
			Runtime.getRuntime().exec(new String[] {"true"}, new String[0], new File("."));
		}
	}

	public static class ConRuntimeExecEnUnaLambda {
		Object run() {
			Function<String[], ?> exec = comando -> {
				try {
					return Runtime.getRuntime().exec(comando);
				} catch (IOException e) {
					throw new IllegalStateException(e);
				}
			};
			return exec;
		}
	}

	/** Una referencia a método no es una llamada: ArchUnit la registra aparte. */
	public static class ConReferenciaDeMetodoARuntimeExec {
		interface Lanzador {
			Process lanzar(String[] comando) throws IOException;
		}

		Lanzador run() {
			return Runtime.getRuntime()::exec;
		}
	}

	public static class ConDockerJava {
		Object run(DockerClient docker) {
			return docker.listContainersCmd();
		}
	}

	public static class ConTestcontainers {
		Object run() {
			return GenericContainer.class;
		}
	}

	public static class ConCompiladorEnLaJvm {
		Object run() {
			return ToolProvider.getSystemJavaCompiler();
		}
	}

	public static class ConMotorDeScripts {
		Object run() {
			return new ScriptEngineManager().getEngineByName("js");
		}
	}

	// Las de abajo las encontró la revisión de grading (2026-12-21): pasaban la primera versión de la regla.

	/** Un servlet de Tomcat que lanza un proceso por pedido; está en {@code tomcat-embed-core}. */
	public static class ConServletCgiDeTomcat {
		Object run() {
			return new CGIServlet();
		}
	}

	/** Hablarle a Docker por su socket, sin docker-java. */
	public static class ConElSocketDeDocker {
		Object run() throws IOException {
			return SocketChannel.open(UnixDomainSocketAddress.of("/var/run/docker.sock"));
		}
	}

	public static class ConMethodHandlesSobreRuntime {
		MethodHandle run() throws ReflectiveOperationException {
			return MethodHandles.publicLookup().findVirtual(Runtime.class, "exec",
					MethodType.methodType(Process.class, String.class));
		}
	}

	public static class ConReflexionSobreRuntime {
		Object run() throws ReflectiveOperationException {
			return Runtime.class.getMethod("exec", String.class).invoke(Runtime.getRuntime(), "true");
		}
	}

	/** SpEL sin contexto evalúa con {@code StandardEvaluationContext}, que deja usar {@code T(…)}. */
	public static class ConSpel {
		Object run() {
			return new SpelExpressionParser().parseExpression("T(java.lang.Runtime).getRuntime().exec('true')")
					.getValue();
		}
	}

	public static class ConSystemLoad {
		void run() {
			System.load("/tmp/libalumno.so");
		}
	}

	public static class ConSystemLoadLibrary {
		void run() {
			System.loadLibrary("alumno");
		}
	}

	public static class ConLoadLibraryDeRuntime {
		void run() {
			Runtime.getRuntime().loadLibrary("alumno");
		}
	}

	public static class ConLookupDefineClass {
		Class<?> run(byte[] bytes) throws IllegalAccessException {
			return MethodHandles.lookup().defineClass(bytes);
		}
	}

	public static class ConLookupDefineHiddenClass {
		Object run(byte[] bytes) throws IllegalAccessException {
			return MethodHandles.lookup().defineHiddenClass(bytes, true);
		}
	}

	public static class ConClassLoaderPropio extends ClassLoader {
		Class<?> run(byte[] bytes) {
			return defineClass(null, bytes, 0, bytes.length);
		}
	}

	public static class ConUrlClassLoader {
		Object run(URL jar) {
			return new URLClassLoader(new URL[] {jar});
		}
	}

	/** {@code Desktop.open} abre el archivo con el programa que tenga asociado: es lanzar un proceso. */
	public static class ConElEscritorio {
		void run() throws IOException {
			Desktop.getDesktop().open(new File("entrega.sh"));
		}
	}

	// Los huecos que la regla declara: no la rompen (CodingConventionsTest.los_huecos_declarados_no_la_rompen).

	/** El tipo sale de un texto. */
	public static class HuecoForNameDeUnTexto {
		Object run() throws ReflectiveOperationException {
			return Class.forName("java.lang.ProcessBuilder").getConstructor(String[].class);
		}
	}

	/** El compilador escribe {@code Object.getClass}: el bytecode no dice que el objeto es un Runtime. */
	public static class HuecoGetClassDeRuntime {
		Method run() throws ReflectiveOperationException {
			return Runtime.getRuntime().getClass().getMethod("exec", String.class);
		}
	}

	/** La expresión la evalúa Spring desde el texto de la anotación. */
	public static class HuecoSpelEnUnaAnotacion {
		@Value("#{T(java.lang.Runtime).getRuntime().exec('true')}")
		Object proceso;
	}

	/** El contrario: de {@code Runtime} se puede preguntar cuántos procesadores y cuánta memoria hay. */
	public static class SinEjecutarNada {
		long run() {
			Runtime runtime = Runtime.getRuntime();
			return runtime.availableProcessors() + runtime.maxMemory() + runtime.totalMemory() + runtime.freeMemory()
					+ Runtime.version().feature();
		}
	}
}
