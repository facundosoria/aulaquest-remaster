package com.aulaquest.grader.worker;

import com.aulaquest.grader.container.ContainerException;
import com.aulaquest.grader.container.ContainerRun;
import com.aulaquest.grader.container.ContainerSpec;

/** Correr un contenedor: {@code ContainerRunner::run}, o uno de mentira en los tests. */
@FunctionalInterface
public interface Containers {

	ContainerRun run(ContainerSpec spec) throws ContainerException;
}
