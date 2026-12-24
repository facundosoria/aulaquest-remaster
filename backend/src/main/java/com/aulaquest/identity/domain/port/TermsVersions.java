package com.aulaquest.identity.domain.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.TermsVersion;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

/** Las versiones publicadas por la organización del hilo. No se cambian ni se borran: no hay con qué. */
public interface TermsVersions {

	TermsVersion save(TermsVersion version);

	/** La vigente. */
	Optional<TermsVersion> findFirstByOrderByNumberDesc();

	Optional<TermsVersion> findByNumber(int number);

	Page<TermsVersion> findAll(Pageable pageable);

	/** Lo que le falta aceptar a la cuenta, sin traer ningún texto: se pregunta en cada pedido. */
	@Query("""
			select max(v.number) as latest, min(v.requiredFrom) as requiredFrom from TermsVersion v
			where v.number > (select coalesce(max(a.number), 0) from TermsAcceptance a where a.accountId = :accountId)
			""")
	Missing missingFor(UUID accountId);

	/** Las dos cosas vienen en {@code null} si no le falta ninguna. */
	interface Missing {

		Integer getLatest();

		Instant getRequiredFrom();
	}
}
