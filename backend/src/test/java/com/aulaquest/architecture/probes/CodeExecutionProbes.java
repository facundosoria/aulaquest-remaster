package com.aulaquest.architecture.probes;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.function.Function;

import javax.script.ScriptEngineManager;
import javax.tools.ToolProvider;

import com.github.dockerjava.api.DockerClient;
import org.testcontainers.containers.GenericContainer;

/**
 * Código que NO se puede escribir en {@code backend/src/main}: cada clase es una forma distinta de
 * ejecutar código fuera del control del monolito (un proceso, un contenedor, o compilar y evaluar
 * código dentro de la JVM). El código de los alumnos corre solo en el worker de {@code grading}
 * (spec de {@code grading}, criterio 19). No se usan: existen para que {@code CodingConventionsTest}
 * compruebe que la regla las frena.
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
}
