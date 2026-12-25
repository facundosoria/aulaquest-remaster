package com.aulaquest.identity.application;

import java.util.List;
import java.util.UUID;

import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.platform.spi.tenant.AllOrganizations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** También las suspendidas: sus datos siguen siendo suyos. */
@Service
public class AllOrganizationsService implements AllOrganizations {

	private final Organizations organizations;

	public AllOrganizationsService(Organizations organizations) {
		this.organizations = organizations;
	}

	@Override
	@Transactional(readOnly = true)
	public List<UUID> ids() {
		return organizations.findAllIds();
	}
}
