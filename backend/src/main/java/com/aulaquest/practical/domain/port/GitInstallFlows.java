package com.aulaquest.practical.domain.port;

import java.util.List;
import java.util.UUID;

import com.aulaquest.practical.domain.GitInstallFlow;

/**
 * Los flujos de conexión, sin filtro de organización. El que llega al callback se toma bloqueado por el hash de su
 * {@code state} ({@link RowLocks#lockInstallFlow}).
 */
public interface GitInstallFlows {

	GitInstallFlow saveAndFlush(GitInstallFlow flow);

	/** Los pendientes (sin usar ni anular) de una organización, para anularlos al pedir otro. */
	List<GitInstallFlow> findByOrganizationIdAndConsumedAtIsNull(UUID organizationId);
}
