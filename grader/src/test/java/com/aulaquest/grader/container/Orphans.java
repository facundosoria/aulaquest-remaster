package com.aulaquest.grader.container;

import java.util.List;
import java.util.UUID;

import com.aulaquest.grader.job.Job;
import tools.jackson.databind.json.JsonMapper;

/** Contenedores como los que deja un worker que murió: andando, con todos sus límites y un sleep que se corta solo. */
public final class Orphans {

	public static final String IMAGE =
			"alpine@sha256:69447917796609cfd4bc55d0e4989e311549510ca3c5ee4eb768e25dce5f78bc";

	private Orphans() {
	}

	/** @return el nombre del contenedor */
	public static String start(DockerApi docker, String owner) throws ContainerException {
		ContainerSpec spec = new ContainerSpec(UUID.randomUUID(), IMAGE, new Job.Limits(0.5, 16, 60, 64),
				List.of("sleep", "90"), null);
		var body = spec.body(JsonMapper.builder().build());
		body.withObjectProperty("Labels").put(ContainerRunner.OWNER_LABEL, owner);
		String name = "grader-it-" + UUID.randomUUID().toString().substring(0, 8);
		docker.create(name, body);
		docker.start(name);
		return name;
	}

	public static int count(DockerApi docker, String owner) throws ContainerException {
		return docker.containers(ContainerRunner.OWNER_LABEL, owner).size();
	}

	public static void remove(DockerApi docker, String name) throws ContainerException {
		docker.remove(name);
	}
}
