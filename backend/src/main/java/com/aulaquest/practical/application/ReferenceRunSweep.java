package com.aulaquest.practical.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.aulaquest.identity.spi.OrganizationDirectory;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.ReferenceRunStatus;
import com.aulaquest.practical.domain.port.ReferenceRuns;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Las pruebas de la solución que quedaron esperando: las que tienen un trabajo por encolar (cola llena, o la segunda de
 * un control a los 10 minutos) y las encoladas cuyo aviso se perdió. En cada organización activa; un error en una se
 * registra y no frena a las demás.
 */
@Service
public class ReferenceRunSweep {

	private static final Logger log = LoggerFactory.getLogger(ReferenceRunSweep.class);

	private final OrganizationDirectory organizations;
	private final ReferenceRuns runs;
	private final ReferenceRunProgress progress;

	public ReferenceRunSweep(OrganizationDirectory organizations, ReferenceRuns runs, ReferenceRunProgress progress) {
		this.organizations = organizations;
		this.runs = runs;
		this.progress = progress;
	}

	public void sweep(Instant at) {
		for (UUID organization : organizations.activeIds()) {
			try {
				TenantScope.run(organization, () -> sweepOrganization(at));
			}
			catch (RuntimeException e) {
				log.error("No se pudo recorrer las pruebas de la organización {}", organization, e);
			}
		}
	}

	private void sweepOrganization(Instant at) {
		List<ReferenceRun> waiting = new ArrayList<>(runs
				.findTop100ByStatusAndNextJobAtLessThanEqualOrderByNextJobAtAscIdAsc(ReferenceRunStatus.QUEUED, at));
		waiting.addAll(runs.findTop100ByStatusAndNextJobAtIsNullOrderByCreatedAtAscIdAsc(ReferenceRunStatus.QUEUED));
		for (ReferenceRun run : waiting) {
			try {
				progress.advance(run.id(), at);
			}
			catch (RuntimeException e) {
				log.error("No se pudo seguir la prueba de la solución {}", run.id(), e);
			}
		}
	}
}
