package com.aulaquest.grader.worker;

import java.io.IOException;
import java.util.List;

import com.aulaquest.grader.archive.ProjectAssembler;
import com.aulaquest.grader.container.ContainerException;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerSpec;
import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;

/**
 * Donde se enchufan el corredor de Java ({@link JavaCorridor}) y la lectura de resultados ({@code grading/T7f}). El
 * ciclo pone la imagen, los límites y el proyecto; esto dice qué se corre y qué resultado dejó.
 */
public interface Corridor {

	/**
	 * Lo que va después del {@code ENTRYPOINT} de la imagen.
	 *
	 * @throws PlanRejected el plan de corrida no se entiende: el trabajo se devuelve {@code REJECTED}
	 */
	List<String> command(Job job) throws PlanRejected;

	/** Qué código se corre, según el plan que {@link #command} ya aceptó. */
	default ProjectAssembler.Code code(Job job) {
		return ProjectAssembler.Code.STUDENT;
	}

	/** Ajusta el proyecto y el contenedor, con el proyecto ya armado y antes de correr. */
	default ContainerSpec prepare(Job job, ProjectAssembler.Project project, ContainerSpec spec) throws IOException {
		return spec;
	}

	/**
	 * El resultado de una corrida. La duración y el tope de la salida los pone el ciclo.
	 *
	 * @throws ContainerException no se sabe si fue la máquina (una señal sin terminar): no se manda nada y el trabajo
	 *                            se vuelve a correr
	 */
	Result result(Job job, ContainerRun run) throws ContainerException;

	/** Un plan que el corredor no acepta; el motivo tiene la forma del de un {@code REJECTED}. */
	final class PlanRejected extends Exception {

		private static final long serialVersionUID = 1L;

		public PlanRejected(String reason) {
			super(reason);
		}
	}
}
