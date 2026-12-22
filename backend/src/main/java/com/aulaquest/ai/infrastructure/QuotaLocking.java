package com.aulaquest.ai.infrastructure;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.aulaquest.ai.domain.QuotaCounter;
import com.aulaquest.ai.domain.port.QuotaCounters;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bloquea el contador con la consulta del repositorio (que filtra por organización) y después lo relee, por si
 * ya estaba cargado en la transacción. El que no existe se inserta ya: queda bloqueado hasta el final de la
 * transacción, y otro que lo quiera crear espera en el índice único.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class QuotaLocking implements QuotaCounters {

	private final QuotaCounterRepository counters;
	private final EntityManager entityManager;

	QuotaLocking(QuotaCounterRepository counters, EntityManager entityManager) {
		this.counters = counters;
		this.entityManager = entityManager;
	}

	@Override
	public QuotaCounter lockOrganization(LocalDate day, Instant now) {
		return counters.findForUpdateByDayAndScope(day, QuotaCounter.Scope.ORG)
				.map(this::reread)
				.orElseGet(() -> counters.saveAndFlush(QuotaCounter.ofOrganization(day, now)));
	}

	@Override
	public QuotaCounter lockUser(LocalDate day, UUID accountId, Instant now) {
		return counters.findForUpdateByDayAndScopeAndAccountId(day, QuotaCounter.Scope.USER, accountId)
				.map(this::reread)
				.orElseGet(() -> counters.saveAndFlush(QuotaCounter.ofUser(day, accountId, now)));
	}

	private QuotaCounter reread(QuotaCounter locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
