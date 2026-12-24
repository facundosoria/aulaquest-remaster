package com.aulaquest.grader.worker;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import com.aulaquest.grader.archive.Folders;
import com.aulaquest.grader.archive.ProjectAssembler;
import com.aulaquest.grader.container.ContainerException;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerSpec;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;

import tools.jackson.databind.JsonNode;

/**
 * Lo que el worker prepara para {@code runner.Runner}: lee las suites del plan de corrida por lo permitido y deja el
 * proyecto solo con {@code .java} y el plan del corredor. Un selector es el nombre completo de una clase de las
 * pruebas; el corredor comprueba que venga de ellas. El resultado lo lee {@link JavaResults}.
 */
public class JavaCorridor implements Corridor {

	/** Va en la raíz del proyecto: ningún archivo del alumno ni de las pruebas tiene esa extensión. */
	static final String PLAN_FILE = "grader.plan";
	/** Entran los informes del corredor en base64, con margen. */
	static final int STDOUT_BYTES = 5 * 1024 * 1024;
	private static final int REFERENCE_SCHEMA = 2;

	private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}(?<!\\.)");
	private static final String NAME = "[A-Za-z_$][A-Za-z0-9_$]*";
	private static final Pattern CLASS = Pattern.compile(NAME + "(\\." + NAME + ")*");

	@Override
	public List<String> command(Job job) throws PlanRejected {
		suites(job.runPlan());
		return List.of("/input/" + PLAN_FILE);
	}

	@Override
	public ProjectAssembler.Code code(Job job) {
		return job.runPlan().path("schema").intValue() == REFERENCE_SCHEMA ? ProjectAssembler.Code.REFERENCE
				: ProjectAssembler.Code.STUDENT;
	}

	@Override
	public Result result(Job job, ContainerRun run) throws ContainerException {
		List<JavaResults.Planned> planned = new ArrayList<>();
		// El plan ya se revisó en command: el id y los puntos de cada suite son los permitidos.
		for (JsonNode suite : job.runPlan().path("suites")) {
			planned.add(new JavaResults.Planned(suite.path("id").asString(), suite.path("points").intValue()));
		}
		return JavaResults.read(planned, run, job.takesReasons());
	}

	@Override
	public ContainerSpec prepare(Job job, ProjectAssembler.Project project, ContainerSpec spec) throws IOException {
		List<String> lines;
		try {
			lines = new ArrayList<>(suites(job.runPlan()));
		} catch (PlanRejected e) {
			throw new IllegalStateException("El plan ya se había revisado.", e);
		}
		// Los datos que las pruebas podrían leer los pondría el alumno: las del docente no traen ninguno.
		List<Path> others;
		try (var walk = Files.walk(project.directory())) {
			others = walk.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
					&& !path.getFileName().toString().endsWith(".java")).toList();
		}
		for (Path other : others) {
			Files.delete(other);
		}
		Path plan = project.directory().resolve(PLAN_FILE);
		if (Files.exists(plan, LinkOption.NOFOLLOW_LINKS)) {
			Folders.delete(plan);
		}
		List<Path> hidden = new ArrayList<>();
		for (String test : project.testFiles()) {
			lines.add("test " + test);
			hidden.add(project.directory().resolve(test));
		}
		Files.write(plan, lines, UTF_8);
		if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
			Files.setPosixFilePermissions(plan, PosixFilePermissions.fromString("rw-r--r--"));
		}
		hidden.add(plan);
		return spec.hiding(hidden, STDOUT_BYTES);
	}

	/**
	 * {@code schema} 1 es el plan de una entrega; 2, el de la prueba de la solución, que además dice
	 * {@code "solution":"REFERENCE"}. Ninguno vale sin lo suyo ni con lo del otro.
	 */
	private static void schema(JsonNode plan) throws PlanRejected {
		boolean reference = plan.path("schema").isInt() && plan.path("schema").intValue() == REFERENCE_SCHEMA;
		only(plan, reference ? Set.of("schema", "stripComponents", "solution", "suites")
				: Set.of("schema", "stripComponents", "suites"));
		if (reference ? !"REFERENCE".equals(plan.path("solution").asString(""))
				: !plan.path("schema").isInt() || plan.path("schema").intValue() != 1) {
			throw new PlanRejected("PLAN_SCHEMA");
		}
	}

	/** Las líneas {@code suite <id> <segundos> <clases>} del plan del corredor. */
	private static List<String> suites(JsonNode plan) throws PlanRejected {
		schema(plan);
		JsonNode suites = plan.path("suites");
		if (!suites.isArray() || suites.isEmpty() || suites.size() > 50) {
			throw new PlanRejected("PLAN_SUITES");
		}
		List<String> lines = new ArrayList<>();
		Set<String> ids = new HashSet<>();
		for (JsonNode suite : suites) {
			only(suite, Set.of("id", "selectors", "timeoutSeconds", "points"));
			String id = suite.path("id").asString("");
			if (!suite.path("id").isString() || !ID.matcher(id).matches() || !ids.add(id)) {
				throw new PlanRejected("PLAN_SUITE_ID");
			}
			StringBuilder line = new StringBuilder("suite ").append(id).append(' ')
					.append(number(suite, "timeoutSeconds", 3600, "PLAN_TIMEOUT"));
			number(suite, "points", 1000, "PLAN_POINTS");
			JsonNode selectors = suite.path("selectors");
			if (!selectors.isArray() || selectors.isEmpty() || selectors.size() > 100) {
				throw new PlanRejected("PLAN_SELECTOR");
			}
			for (JsonNode selector : selectors) {
				String name = selector.asString("");
				if (!selector.isString() || name.length() > 300 || !CLASS.matcher(name).matches()) {
					throw new PlanRejected("PLAN_SELECTOR");
				}
				line.append(' ').append(name);
			}
			lines.add(line.toString());
		}
		return lines;
	}

	private static void only(JsonNode object, Set<String> keys) throws PlanRejected {
		if (!object.isObject() || !keys.containsAll(object.propertyNames())) {
			throw new PlanRejected("PLAN_UNKNOWN_KEY");
		}
	}

	private static int number(JsonNode suite, String key, int max, String reason) throws PlanRejected {
		JsonNode value = suite.path(key);
		if (!value.isInt() || value.intValue() < 1 || value.intValue() > max) {
			throw new PlanRejected(reason);
		}
		return value.intValue();
	}
}
