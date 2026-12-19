package com.aulaquest.identity.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Organization;

public interface Organizations {

	Organization save(Organization organization);

	Optional<Organization> findById(UUID id);

	Optional<Organization> findBySlug(String slug);

	boolean existsBySlug(String slug);

	boolean existsByName(String name);
}
