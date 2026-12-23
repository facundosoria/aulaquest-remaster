package com.aulaquest.economy.application;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.CohortStatus;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.economy.domain.AccountStatus;
import com.aulaquest.economy.domain.port.Accounts;
import com.aulaquest.identity.spi.OrganizationDirectory;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

/**
 * Cierra las cuentas que quedaron abiertas porque se perdió un aviso de {@code courses} ({@code PLAN.md} §11
 * n.º 500 a 503): las de quien ya no cursa y las de una cohorte archivada, por el mismo camino que el oyente
 * ({@link AccountLifecycle}). Organización por organización y cohorte por cohorte, con una pregunta por
 * cohorte a {@code courses}; solo las candidatas se miran una por una, con la cuenta bloqueada.
 *
 * <p>Ante la duda no cierra: si {@code courses} falla, o la cohorte no aparece (dada de baja), la cuenta queda
 * como está. Un error en una cuenta o en una cohorte se registra y no frena a las demás; mañana se reintenta.
 */
@Service
public class AccountSweep {

	static final int BATCH = 200;

	private static final Logger log = LoggerFactory.getLogger(AccountSweep.class);
	private static final UUID FIRST = new UUID(0, 0);

	private final OrganizationDirectory organizations;
	private final Accounts accounts;
	private final CohortDirectory cohorts;
	private final CohortRoster roster;
	private final AccountLifecycle lifecycle;

	public AccountSweep(OrganizationDirectory organizations, Accounts accounts, CohortDirectory cohorts,
			CohortRoster roster, AccountLifecycle lifecycle) {
		this.organizations = organizations;
		this.accounts = accounts;
		this.cohorts = cohorts;
		this.roster = roster;
		this.lifecycle = lifecycle;
	}

	/** @return cuántas cuentas cerró en todas las organizaciones activas */
	public int sweep() {
		int closed = 0;
		for (UUID organization : organizations.activeIds()) {
			try {
				closed += sweepOrganization(organization);
			} catch (RuntimeException e) {
				log.error("No se pudo repasar las cuentas de la organización {}", organization, e);
			}
		}
		return closed;
	}

	/** @return cuántas cuentas cerró en esa organización */
	public int sweepOrganization(UUID organizationId) {
		return TenantScope.call(organizationId, () -> {
			int closed = 0;
			for (UUID cohortId : accounts.findCohortIdsWithStatusNot(AccountStatus.ARCHIVED)) {
				try {
					closed += sweepCohort(cohortId);
				} catch (RuntimeException e) {
					log.error("No se pudo repasar las cuentas de la cohorte {} (organización {})", cohortId,
							organizationId, e);
				}
			}
			return closed;
		});
	}

	/**
	 * Primero los retiros y después el archivo, como habrían llegado los avisos: así el retirado de una cohorte
	 * archivada deja de ver su cuenta. Si un retiro falla, la cohorte no se archiva hasta que salga. Solo se
	 * miran las abiertas: una cerrada por retiro cuya reinscripción perdió el aviso se archiva como retirada.
	 */
	private int sweepCohort(UUID cohortId) {
		Optional<CohortSummary> cohort = cohorts.find(cohortId);
		if (cohort.isEmpty()) {
			return 0;
		}
		Set<UUID> studying = roster.validatedStudents(cohortId).stream().map(RosterStudent::accountId)
				.collect(Collectors.toSet());
		int closed = 0;
		boolean failed = false;
		List<Accounts.AccountKey> batch;
		UUID after = FIRST;
		do {
			batch = accounts.findKeysByCohortIdAndStatusAfter(cohortId, AccountStatus.OPEN, after, Limit.of(BATCH));
			for (Accounts.AccountKey key : batch) {
				after = key.getId();
				if (studying.contains(key.getStudentId())) {
					continue;
				}
				try {
					if (lifecycle.closeIfNotStudying(cohortId, key.getStudentId())) {
						closed++;
					}
				} catch (RuntimeException e) {
					failed = true;
					log.error("No se pudo cerrar la cuenta {} de la cohorte {}", key.getId(), cohortId, e);
				}
			}
		} while (batch.size() == BATCH);
		if (!failed && cohort.get().status() == CohortStatus.ARCHIVED) {
			closed += lifecycle.archived(cohortId);
		}
		return closed;
	}
}
