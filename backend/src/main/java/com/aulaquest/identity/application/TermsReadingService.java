package com.aulaquest.identity.application;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.domain.port.TermsAcceptances;
import com.aulaquest.identity.domain.port.TermsVersions;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leer los términos publicados, las aceptaciones propias y, para el administrador, cuántos aceptaron. */
@Service
public class TermsReadingService {

	/** Las que ya eligieron su clave. Las pendientes, suspendidas y dadas de baja no se cuentan. */
	private static final Set<AccountStatus> ACTIVATED = EnumSet.of(AccountStatus.ACTIVE, AccountStatus.PENDING_COURSE);
	private static final Sort NEWEST_VERSION_FIRST = Sort.by(Sort.Order.desc("number"));

	private final TermsVersions versions;
	private final TermsAcceptances acceptances;
	private final Accounts accounts;
	private final Organizations organizations;

	public TermsReadingService(TermsVersions versions, TermsAcceptances acceptances, Accounts accounts,
			Organizations organizations) {
		this.versions = versions;
		this.acceptances = acceptances;
		this.accounts = accounts;
		this.organizations = organizations;
	}

	/** La vigente de esa organización, o vacío si todavía no publicó ninguna. Sin sesión. */
	public Optional<TermsVersionView> current(String organizationSlug) {
		return in(organizationSlug, () -> versions.findFirstByOrderByNumberDesc().map(TermsVersionView::of));
	}

	/** Una publicada, vigente o anterior. Sin sesión. */
	public TermsVersionView published(String organizationSlug, int number) {
		return in(organizationSlug, () -> versions.findByNumber(number).map(TermsVersionView::of))
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa versión."));
	}

	@Transactional(readOnly = true)
	public Page<TermsAcceptanceView> ownAcceptances(AuthenticatedUser user, int page, int size) {
		return acceptances.findByAccountId(user.accountId(), Pages.request(page, size, NEWEST_VERSION_FIRST))
				.map(TermsAcceptanceView::of);
	}

	@Transactional(readOnly = true)
	public Page<TermsVersionSummary> versions(int page, int size) {
		long activated = accounts.countByStatusIn(ACTIVATED);
		List<Integer> latest = acceptances.latestAcceptedByAccountsIn(ACTIVATED);
		return versions.findAll(Pages.request(page, size, NEWEST_VERSION_FIRST)).map(version -> {
			long accepted = latest.stream().filter(number -> number >= version.number()).count();
			return new TermsVersionSummary(version.number(), version.publishedAt(), version.publishedBy(),
					version.requiredFrom(), accepted, activated - accepted);
		});
	}

	/** Una organización que no existe o está suspendida es 404, como al pedir una clave nueva. */
	private <T> T in(String organizationSlug, Supplier<T> query) {
		Organization organization = organizations.findBySlug(organizationSlug.strip().toLowerCase(Locale.ROOT))
				.filter(Organization::isActive)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa organización."));
		return TenantScope.call(organization.id(), query::get);
	}
}
