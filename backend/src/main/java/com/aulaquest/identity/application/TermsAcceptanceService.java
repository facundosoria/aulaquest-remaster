package com.aulaquest.identity.application;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.domain.TermsAcceptance;
import com.aulaquest.identity.domain.TermsVersion;
import com.aulaquest.identity.domain.port.TermsAcceptances;
import com.aulaquest.identity.domain.port.TermsVersions;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Aceptar los términos con la sesión abierta. */
@Service
public class TermsAcceptanceService {

	private static final String ONE_PER_VERSION = "identity_terms_acceptance_account_key";

	private final TermsVersions versions;
	private final TermsAcceptances acceptances;
	private final Clock clock;
	private final TransactionTemplate write;

	public TermsAcceptanceService(TermsVersions versions, TermsAcceptances acceptances, Clock clock,
			PlatformTransactionManager transactions) {
		this.versions = versions;
		this.acceptances = acceptances;
		this.clock = clock;
		this.write = new TransactionTemplate(transactions);
	}

	/**
	 * Acepta la versión vigente. Repetirlo, también a la vez, no suma otra constancia ni falla: no hace falta bloquear,
	 * la base admite una por cuenta y versión.
	 *
	 * @throws ProblemException 409 {@code terms-outdated} si no es la vigente
	 */
	public void accept(AuthenticatedUser user, int number) {
		try {
			write.executeWithoutResult(tx -> {
				TermsVersion current = versions.findFirstByOrderByNumberDesc().orElse(null);
				requireCurrent(current, number);
				UUID account = user.accountId();
				if (!acceptances.existsByAccountIdAndNumber(account, number)) {
					acceptances.saveAndFlush(
							new TermsAcceptance(account, current, TermsAcceptance.Step.SESSION, clock.instant()));
				}
			});
		} catch (DataIntegrityViolationException e) {
			// El otro pedido la guardó primero: es la misma.
			if (!(e.getCause() instanceof ConstraintViolationException violation
					&& ONE_PER_VERSION.equals(violation.getConstraintName()))) {
				throw e;
			}
		}
	}

	/** Que {@code number} sea el de {@code current}, la vigente ({@code null} si no hay ninguna). */
	static void requireCurrent(TermsVersion current, Integer number) {
		if (current == null) {
			throw new ProblemException(ProblemType.TERMS_OUTDATED, "No hay ningún texto publicado.");
		}
		if (number == null || number != current.number()) {
			throw new ProblemException(ProblemType.TERMS_OUTDATED, "La versión vigente es la " + current.number() + ".",
					Map.of("currentVersion", current.number()));
		}
	}
}
