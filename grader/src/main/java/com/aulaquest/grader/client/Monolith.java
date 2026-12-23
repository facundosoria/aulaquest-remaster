package com.aulaquest.grader.client;

import java.nio.file.Path;
import java.util.Optional;

import com.aulaquest.grader.job.Job;
import com.aulaquest.grader.job.Result;

/** Los tres pedidos del contrato, como los usa el ciclo: {@link MonolithClient}, o uno de mentira en los tests. */
public interface Monolith {

	Optional<Job> claim() throws MonolithException;

	void download(Job job, MonolithClient.FileKind kind, Path target) throws MonolithException;

	MonolithClient.Receipt submit(Job job, Result result) throws MonolithException;
}
