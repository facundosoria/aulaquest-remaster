package com.aulaquest.identity.infrastructure;

import java.util.UUID;

import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.port.Organizations;
import org.springframework.data.repository.Repository;

public interface OrganizationRepository extends Repository<Organization, UUID>, Organizations {
}
