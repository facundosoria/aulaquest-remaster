package com.aulaquest.grader.runner;

import java.io.IOException;
import java.lang.module.ModuleFinder;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Los nombres que ninguna clase del proyecto puede usar, sacados del jar de la consola de JUnit y de los módulos del
 * JDK que está corriendo. Es el único punto que mira los nombres de las clases compiladas.
 *
 * <p>Una clase cuyo nombre completo es un paquete, o el comienzo de uno, se lo queda: con {@code org/hamcrest.java},
 * el {@code import org.hamcrest.MatcherAssert} de una prueba trae la clase anidada del alumno. Y dentro de un paquete
 * de la consola no va ninguna: en el classpath de la suite gana el jar, pero {@code javac} compiló contra la fuente.
 */
final class Reserved {

	private static final String CLASS = ".class";

	/** Cada paquete de la consola y del JDK, y cada comienzo de uno. */
	private final Set<String> packages = new HashSet<>();
	/** Los dos primeros tramos de los paquetes de la consola ({@code org/junit}): adentro no va nada. */
	private final Set<String> framework = new HashSet<>();

	static Reserved of(Path junit) throws IOException {
		Reserved reserved = new Reserved();
		try (JarFile jar = new JarFile(junit.toFile())) {
			jar.stream().map(JarEntry::getName).filter(name -> name.endsWith(CLASS))
					.map(name -> name.replaceFirst("^META-INF/versions/[0-9]+/", ""))
					.filter(name -> name.indexOf('/') > 0)
					.forEach(name -> reserved.console(name.substring(0, name.lastIndexOf('/'))));
		}
		ModuleFinder.ofSystem().findAll().forEach(
				module -> module.descriptor().packages().forEach(name -> reserved.add(name.replace('.', '/'))));
		return reserved;
	}

	private void console(String name) {
		add(name);
		int second = name.indexOf('/', name.indexOf('/') + 1);
		framework.add(second < 0 ? name : name.substring(0, second));
	}

	private void add(String name) {
		for (int end = name.length(); end > 0; end = name.lastIndexOf('/', end - 1)) {
			packages.add(name.substring(0, end));
		}
	}

	/** @param file una clase compilada, con su ruta: {@code org/hamcrest$MatcherAssert.class} */
	boolean forbids(String file) {
		String name = file.substring(0, file.length() - CLASS.length());
		// La de primer nivel: la anidada llega a las pruebas a través de ella.
		int nested = name.indexOf('$', name.lastIndexOf('/') + 2);
		if (nested > 0) {
			name = name.substring(0, nested);
		}
		if (packages.contains(name)) {
			return true;
		}
		for (int end = name.lastIndexOf('/'); end > 0; end = name.lastIndexOf('/', end - 1)) {
			if (framework.contains(name.substring(0, end))) {
				return true;
			}
		}
		return false;
	}

	/** Si es el primer tramo de un paquete de Java o de JUnit. */
	boolean root(String name) {
		return packages.contains(name);
	}
}
