package com.aulaquest.roadmap.application;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.aulaquest.roadmap.domain.Roadmap;
import com.aulaquest.roadmap.domain.port.Roadmaps;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El único que crea el camino de una cohorte: nace con la primera sección. Lo crea en una transacción propia
 * ({@code REQUIRES_NEW}) que confirma antes de volver, así quien escribe después lo bloquea. Si otro lo crea a la vez,
 * pierde contra el único {@code (organization_id, cohort_id)} y el camino igual existe (como
 * {@code economy.application.AccountOpener}). Quien llama ya revisó que puede escribir en esa cohorte.
 */
@Component
class RoadmapOpener {

	/** El único del camino por cohorte, con el nombre que le da la migración. */
	static final String COHORT_CONSTRAINT = "roadmap_roadmap_cohort_key";

	private final Roadmaps roadmaps;
	private final TransactionTemplate ownTransaction;
	private final Clock clock;

	RoadmapOpener(Roadmaps roadmaps, PlatformTransactionManager transactions, Clock clock) {
		this.roadmaps = roadmaps;
		this.ownTransaction = new TransactionTemplate(transactions);
		this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.clock = clock;
	}

	void ensure(UUID cohortId) {
		try {
			ownTransaction.executeWithoutResult(status -> {
				if (roadmaps.findByCohortId(cohortId).isEmpty()) {
					roadmaps.saveAndFlush(new Roadmap(cohortId, clock.instant().truncatedTo(ChronoUnit.MICROS)));
				}
			});
		} catch (DataIntegrityViolationException createdByAnother) {
			if (!UniqueKeys.violated(createdByAnother, COHORT_CONSTRAINT)) {
				throw createdByAnother;
			}
		}
	}
}
