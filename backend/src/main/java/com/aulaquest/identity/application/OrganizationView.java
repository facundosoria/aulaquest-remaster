package com.aulaquest.identity.application;

import java.util.UUID;

import com.aulaquest.identity.domain.Organization;

public record OrganizationView(UUID id, String slug, String name) {

	static OrganizationView of(Organization organization) {
		return new OrganizationView(organization.id(), organization.slug(), organization.name());
	}
}
