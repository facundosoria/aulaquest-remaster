package com.aulaquest.identity.application;

import java.util.List;
import java.util.UUID;

import com.aulaquest.identity.domain.OrganizationStatus;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.spi.OrganizationDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Las organizaciones activas para los demás módulos ({@link OrganizationDirectory}). */
@Service
public class OrganizationDirectoryService implements OrganizationDirectory {

	private final Organizations organizations;

	public OrganizationDirectoryService(Organizations organizations) {
		this.organizations = organizations;
	}

	@Override
	@Transactional(readOnly = true)
	public List<UUID> activeIds() {
		return organizations.findIdsByStatus(OrganizationStatus.ACTIVE);
	}
}
