package com.aulaquest.testsupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Lo que los tests leen del árbol de fuentes: qué módulos hay y cuál depende de cuál. */
public final class SourceTree {

	public static final String ROOT_PACKAGE = "com.aulaquest";

	private static final Pattern MODULE_REFERENCE = Pattern.compile("com\\.aulaquest\\.([a-z]+)\\.");

	private final Path projectDir;
	private final Path modulesDir;

	public SourceTree(Path projectDir) {
		this.projectDir = projectDir;
		this.modulesDir = projectDir.resolve("src/main/java/com/aulaquest");
	}

	/** El del proyecto en el que corre el test: Maven lo pasa en {@code basedir}. */
	public static SourceTree ofProject() {
		return new SourceTree(Path.of(System.getProperty("basedir", "")));
	}

	public Path modulesDir() {
		return modulesDir;
	}

	public Path migrationsDir() {
		return projectDir.resolve("src/main/resources/db/migration");
	}

	public Set<String> modules() {
		try (Stream<Path> children = Files.list(modulesDir)) {
			Set<String> modules = new TreeSet<>();
			children.filter(Files::isDirectory).forEach(dir -> modules.add(dir.getFileName().toString()));
			return modules;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Los módulos pedidos más los que dependen de ellos, directa o indirectamente. */
	public Set<String> withDependents(Collection<String> selected) {
		Map<String, Set<String>> dependents = dependentsByModule();
		Set<String> result = new TreeSet<>(selected);
		Deque<String> pending = new ArrayDeque<>(selected);
		while (!pending.isEmpty()) {
			for (String dependent : dependents.getOrDefault(pending.pop(), Set.of())) {
				if (result.add(dependent)) {
					pending.push(dependent);
				}
			}
		}
		return result;
	}

	private Map<String, Set<String>> dependentsByModule() {
		Set<String> modules = modules();
		Map<String, Set<String>> dependents = new HashMap<>();
		for (String module : modules) {
			for (String used : modulesReferencedBy(module)) {
				if (modules.contains(used) && !used.equals(module)) {
					dependents.computeIfAbsent(used, key -> new TreeSet<>()).add(module);
				}
			}
		}
		return dependents;
	}

	private Set<String> modulesReferencedBy(String module) {
		Set<String> referenced = new TreeSet<>();
		try (Stream<Path> files = Files.walk(modulesDir.resolve(module))) {
			files.filter(file -> file.toString().endsWith(".java")).forEach(file -> {
				Matcher matcher = MODULE_REFERENCE.matcher(read(file));
				while (matcher.find()) {
					referenced.add(matcher.group(1));
				}
			});
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return referenced;
	}

	private static String read(Path file) {
		try {
			return Files.readString(file);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
