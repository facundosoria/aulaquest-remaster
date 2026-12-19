package com.aulaquest.testsupport;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.junit.platform.engine.FilterResult;
import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.launcher.PostDiscoveryFilter;

/**
 * Acota una corrida a los módulos tocados. JUnit lo carga solo (META-INF/services), así que vale
 * igual para Maven y para el IDE.
 *
 * <ul>
 *   <li>{@code -Drapido=identity}: solo los tests de ese módulo.</li>
 *   <li>{@code -Dmodulo=identity}: los de ese módulo, los de los módulos que dependen de él y los
 *       transversales (arquitectura, infraestructura de tests, arranque).</li>
 * </ul>
 *
 * <p>Los dos aceptan varios módulos separados por coma. Sin ninguno, corre todo.
 */
public class ModuleTestFilter implements PostDiscoveryFilter {

	private static final String MODULE_PREFIX = SourceTree.ROOT_PACKAGE + ".";

	private final Selection selection;

	public ModuleTestFilter() {
		this.selection = selectionOrExplain();
	}

	ModuleTestFilter(String rapido, String modulo, SourceTree sources) {
		this.selection = Selection.of(rapido, modulo, sources);
	}

	/** Si el pedido es inválido, el motivo tiene que verse en la salida de Maven y no solo en un volcado. */
	private static Selection selectionOrExplain() {
		try {
			return Selection.of(System.getProperty("rapido"), System.getProperty("modulo"), SourceTree.ofProject());
		} catch (IllegalArgumentException e) {
			System.err.println("[tests] " + e.getMessage());
			throw e;
		}
	}

	@Override
	public FilterResult apply(TestDescriptor descriptor) {
		return FilterResult.includedIf(testClass(descriptor).map(this::includes).orElse(true));
	}

	boolean includes(String testClassName) {
		if (selection.modules() == null) {
			return true;
		}
		String module = moduleOf(testClassName);
		return module.isEmpty() ? selection.includeCrossCutting() : selection.modules().contains(module);
	}

	Set<String> modules() {
		return selection.modules();
	}

	/** El módulo de una clase de test, o vacío si es transversal. */
	private String moduleOf(String className) {
		if (!className.startsWith(MODULE_PREFIX)) {
			return "";
		}
		String first = className.substring(MODULE_PREFIX.length()).split("\\.")[0];
		return selection.knownModules().contains(first) ? first : "";
	}

	/** JUnit filtra las hojas (métodos, reglas de ArchUnit): la clase está en algún ancestro. */
	private static Optional<String> testClass(TestDescriptor descriptor) {
		for (TestDescriptor current = descriptor; current != null; current = current.getParent().orElse(null)) {
			if (current.getSource().orElse(null) instanceof ClassSource source) {
				return Optional.of(source.getClassName());
			}
		}
		return Optional.empty();
	}

	/** @param modules {@code null} si no se pidió ningún filtro */
	private record Selection(Set<String> modules, Set<String> knownModules, boolean includeCrossCutting) {

		static Selection of(String rapido, String modulo, SourceTree sources) {
			if (rapido != null && modulo != null) {
				throw new IllegalArgumentException("Usar -Drapido o -Dmodulo, no los dos.");
			}
			if (rapido == null && modulo == null) {
				return new Selection(null, Set.of(), true);
			}
			Set<String> known = sources.modules();
			List<String> requested = Arrays.stream((rapido != null ? rapido : modulo).split(","))
					.map(String::trim).toList();
			for (String module : requested) {
				if (!known.contains(module)) {
					throw new IllegalArgumentException("No existe el módulo '" + module + "'. Módulos: " + known);
				}
			}
			return rapido != null
					? new Selection(new TreeSet<>(requested), known, false)
					: new Selection(sources.withDependents(requested), known, true);
		}
	}
}
