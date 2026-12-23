package com.aulaquest.grader.runner;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.Elements;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.PackageTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;

/**
 * Que ninguna clase del alumno tape, en las pruebas, un nombre de Java o de JUnit: una {@code Math} o una
 * {@code Assertions} propia junto a la prueba la haría aprobar con cualquier solución. No mira cómo está escrito el
 * código: le pregunta al compilador qué es cada nombre sin calificar de las pruebas. Si es algo del alumno, solo vale
 * cuando nada más ofrece ese nombre, o cuando la prueba lo importa por su nombre completo.
 */
final class Shadows {

	private Shadows() {
	}

	/**
	 * @param tests    las fuentes de las pruebas que se compilaron
	 * @param build    las clases compiladas de todo el proyecto
	 * @param declared las clases de primer nivel de las pruebas; el resto de {@code build} es del alumno
	 * @param reserved los primeros tramos de los paquetes de Java y de JUnit ({@code org.junit...})
	 * @return el nombre de lo que tapa; vacío si nada
	 * @throws IOException si el compilador no puede volver a leer las pruebas: sin eso no se puede asegurar nada
	 */
	static Optional<String> find(List<Path> tests, Path build, String junit, Set<String> declared, Reserved reserved)
			throws IOException {
		if (tests.isEmpty()) {
			return Optional.empty();
		}
		var compiler = ToolProvider.getSystemJavaCompiler();
		var diagnostics = new DiagnosticCollector<JavaFileObject>();
		try (StandardJavaFileManager manager = compiler.getStandardFileManager(null, null, UTF_8)) {
			JavacTask task = (JavacTask) compiler.getTask(null, manager, diagnostics,
					List.of("-proc:none", "-nowarn", "-classpath", build + File.pathSeparator + junit), null,
					manager.getJavaFileObjectsFromPaths(tests));
			Iterable<? extends CompilationUnitTree> units = task.parse();
			task.analyze();
			if (diagnostics.getDiagnostics().stream().anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR)) {
				throw new IOException("Las pruebas no se pueden volver a leer.");
			}
			Scan scan = new Scan(Trees.instance(task), task.getElements(), build, declared, reserved);
			for (CompilationUnitTree unit : units) {
				scan.unit(unit);
				if (scan.found != null) {
					return Optional.of(scan.found);
				}
			}
			return Optional.empty();
		}
	}

	/** Un {@code import}: {@code owner.name}; {@code name} es {@code *} en los de asterisco. */
	private record Import(boolean isStatic, String owner, String name) {
	}

	private static final class Scan extends TreePathScanner<Void, Void> {

		private final Trees trees;
		private final Elements elements;
		private final Path build;
		private final Set<String> declared;
		private final Reserved reserved;
		private final List<Import> imports = new ArrayList<>();
		private String found;

		private Scan(Trees trees, Elements elements, Path build, Set<String> declared, Reserved reserved) {
			this.trees = trees;
			this.elements = elements;
			this.build = build;
			this.declared = declared;
			this.reserved = reserved;
		}

		private void unit(CompilationUnitTree unit) {
			imports.clear();
			for (ImportTree tree : unit.getImports()) {
				if (tree.getQualifiedIdentifier() instanceof MemberSelectTree select) {
					imports.add(new Import(tree.isStatic(), select.getExpression().toString(),
							select.getIdentifier().toString()));
				}
			}
			scan(unit, null);
		}

		@Override
		public Void visitImport(ImportTree tree, Void unused) {
			return null;
		}

		@Override
		public Void visitPackage(PackageTree tree, Void unused) {
			return null;
		}

		@Override
		public Void visitIdentifier(IdentifierTree tree, Void unused) {
			Element element = trees.getElement(getCurrentPath());
			if (found == null && element != null && students(element)) {
				String name = tree.getName().toString();
				if (root(name) || taken(name, element)) {
					found = element instanceof TypeElement type ? type.getQualifiedName().toString()
							: element.getEnclosingElement() + "." + name;
				}
			}
			return null;
		}

		/** Si es el primer tramo de un paquete de Java, de JUnit o de las pruebas. */
		private boolean root(String name) {
			return reserved.root(name) || declared.stream().anyMatch(type -> type.startsWith(name + "."));
		}

		/** Si eso está en una clase compilada que no es de las pruebas. */
		private boolean students(Element element) {
			Element top = element;
			while (top.getEnclosingElement() != null && top.getEnclosingElement().getKind() != ElementKind.PACKAGE) {
				top = top.getEnclosingElement();
			}
			if (!(top instanceof TypeElement type)) {
				return false;
			}
			String name = type.getQualifiedName().toString();
			return !declared.contains(name) && Files.exists(build.resolve(name.replace('.', '/') + ".class"));
		}

		/** Si Java o JUnit ofrecen ese mismo nombre en este archivo. */
		private boolean taken(String name, Element element) {
			boolean isType = element.getKind().isClass() || element.getKind().isInterface();
			// Importarlo por su nombre completo es decir cuál se quiere: eso solo lo escribe el docente.
			if (isType && imports.stream().anyMatch(i -> i.name().equals(name)
					&& (i.owner() + "." + name).contentEquals(((TypeElement) element).getQualifiedName()))) {
				return false;
			}
			if (!isType && imports.stream().anyMatch(i -> i.isStatic() && i.name().equals(name)
					&& isStudents(i.owner()))) {
				return false;
			}
			if (platform("java.lang." + name)) {
				return true;
			}
			for (Import i : imports) {
				if (i.name().equals("*") ? platform(i.owner() + "." + name) : i.name().equals(name)
						&& !isStudents(i.owner())) {
					return true;
				}
				// Un campo o un método del alumno que tapa al que entra por un import static.
				if (!isType && i.isStatic() && (i.name().equals("*") || i.name().equals(name))
						&& hasMember(i.owner(), name)) {
					return true;
				}
			}
			return false;
		}

		private boolean platform(String qualified) {
			TypeElement type = elements.getTypeElement(qualified);
			return type != null && !students(type);
		}

		/** Si el dueño de un import es una clase o un paquete del alumno. */
		private boolean isStudents(String owner) {
			TypeElement type = elements.getTypeElement(owner);
			return type != null ? students(type) : Files.isDirectory(build.resolve(owner.replace('.', '/')));
		}

		private boolean hasMember(String owner, String name) {
			TypeElement type = elements.getTypeElement(owner);
			return type != null && !students(type) && elements.getAllMembers(type).stream()
					.anyMatch(member -> member.getSimpleName().contentEquals(name));
		}
	}
}
