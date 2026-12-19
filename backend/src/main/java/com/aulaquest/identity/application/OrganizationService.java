package com.aulaquest.identity.application;

import java.time.Clock;
import java.util.Optional;

import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Todavía sin endpoints: las organizaciones las crean los datos de arranque del perfil local y los tests. */
@Service
public class OrganizationService {

	private final Organizations organizations;
	private final Clock clock;

	public OrganizationService(Organizations organizations, Clock clock) {
		this.organizations = organizations;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Optional<OrganizationView> find(String slug) {
		return organizations.findBySlug(slug).map(OrganizationView::of);
	}

	@Transactional
	public OrganizationView create(String slug, String name) {
		Organization organization = new Organization(slug, name, clock.instant());
		if (organizations.existsBySlug(organization.slug()) || organizations.existsByName(organization.name())) {
			throw new ProblemException(ProblemType.CONFLICT, "Ya existe una organización con ese nombre.");
		}
		return OrganizationView.of(organizations.save(organization));
	}
}
