package com.aulaquest.grader;

import java.io.PrintStream;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.function.UnaryOperator;

import com.aulaquest.grader.config.ConfigException;
import com.aulaquest.grader.config.GraderConfig;

/**
 * El arranque del worker: un argumento, el archivo de configuración. Con una configuración que no vale no arranca
 * (criterio 29). El ciclo de pedir y correr trabajos todavía no está ({@code grading/T7d}).
 */
public final class GraderMain {

	private GraderMain() {
	}

	public static void main(String[] args) {
		System.exit(run(args, System::getenv, System.out, System.err));
	}

	static int run(String[] args, UnaryOperator<String> environment, PrintStream out, PrintStream err) {
		if (args.length != 1) {
			err.println("Uso: grader <archivo de configuración>");
			return 2;
		}
		try {
			GraderConfig config = GraderConfig.load(Path.of(args[0]), environment);
			out.println("Configuración válida: " + config);
			out.println("El ciclo de trabajo todavía no está: no se pide ni se corre nada.");
			return 0;
		} catch (ConfigException e) {
			err.println("El worker no arranca: " + e.getMessage());
			return 1;
		} catch (InvalidPathException e) {
			err.println("El worker no arranca: la ruta de la configuración no es válida.");
			return 1;
		}
	}
}
