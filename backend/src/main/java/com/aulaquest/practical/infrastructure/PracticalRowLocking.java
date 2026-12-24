package com.aulaquest.practical.infrastructure;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.practical.domain.GitConnection;
import com.aulaquest.practical.domain.GitInstallFlow;
import com.aulaquest.practical.domain.PracticalContent;
import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.Submission;
import com.aulaquest.practical.domain.Workspace;
import com.aulaquest.practical.domain.port.RowLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

/**
 * Bloquea con la consulta del repositorio y después relee la fila: si ya estaba cargada en la transacción,
 * Hibernate devuelve esa instancia con lo que tenía antes de esperar el bloqueo, y {@code refresh} la pisa con lo que
 * hay en la base. Como {@code grading.GradingRowLocking}.
 */
@Component
class PracticalRowLocking implements RowLocks {

	private final PracticalGitConnectionRepository connections;
	private final PracticalGitInstallFlowRepository flows;
	private final PracticalContentRepository contents;
	private final PracticalWorkspaceRepository workspaces;
	private final PracticalSubmissionRepository submissions;
	private final PracticalReferenceRunRepository referenceRuns;
	private final EntityManager entityManager;

	PracticalRowLocking(PracticalGitConnectionRepository connections, PracticalGitInstallFlowRepository flows,
			PracticalContentRepository contents, PracticalWorkspaceRepository workspaces,
			PracticalSubmissionRepository submissions, PracticalReferenceRunRepository referenceRuns,
			EntityManager entityManager) {
		this.connections = connections;
		this.flows = flows;
		this.contents = contents;
		this.workspaces = workspaces;
		this.submissions = submissions;
		this.referenceRuns = referenceRuns;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<GitConnection> lockConnection() {
		return connections.findForUpdateFirstBy().map(this::reread);
	}

	@Override
	public Optional<GitInstallFlow> lockInstallFlow(String stateHash) {
		return flows.findForUpdateByStateHash(stateHash).map(this::reread);
	}

	@Override
	public Optional<PracticalContent> lockContent(UUID challengeId) {
		return contents.findForUpdateByChallengeId(challengeId).map(this::reread);
	}

	@Override
	public Optional<ReferenceRun> lockReferenceRun(UUID runId) {
		return referenceRuns.findForUpdateById(runId).map(this::reread);
	}

	@Override
	public Optional<Workspace> lockWorkspace(UUID attemptId) {
		return workspaces.findForUpdateByAttemptId(attemptId).map(this::reread);
	}

	@Override
	public Optional<Submission> lockSubmission(UUID submissionId) {
		return submissions.findForUpdateById(submissionId).map(this::reread);
	}

	@Override
	public Optional<Submission> lockSubmissionByKey(String requestKey) {
		return submissions.findForUpdateByRequestKey(requestKey).map(this::reread)
				.filter(submission -> Objects.equals(submission.requestKey(), requestKey));
	}

	private <T> T reread(T locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
