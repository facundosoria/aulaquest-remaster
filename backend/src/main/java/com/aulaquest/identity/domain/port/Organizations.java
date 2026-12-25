package com.aulaquest.identity.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.OrganizationStatus;
import org.springframework.data.jpa.repository.Query;

public interface Organizations {

	Organization save(Organization organization);

	Optional<Organization> findById(UUID id);

	Optional<Organization> findBySlug(String slug);

	boolean existsBySlug(String slug);

	boolean existsByName(String name);

	/** Solo los ids, ordenados para que recorrerlas sea siempre en el mismo orden. */
	@Query("select o.id from Organization o where o.status = :status order by o.id")
	List<UUID> findIdsByStatus(OrganizationStatus status);

	@Query("select o.id from Organization o order by o.id")
	List<UUID> findAllIds();
}
