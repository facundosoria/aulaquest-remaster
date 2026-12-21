package com.aulaquest.community.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.Tag;
import com.aulaquest.community.domain.TagCount;
import org.springframework.data.domain.Pageable;

/** Las etiquetas de las cohortes de la organización del hilo. */
public interface Tags {

	Tag saveAndFlush(Tag tag);

	Optional<Tag> findByCohortIdAndName(UUID cohortId, String name);

	List<Tag> findByCohortIdAndNameIn(UUID cohortId, Collection<String> names);

	List<Tag> findByIdIn(Collection<UUID> ids);

	/** Las más usadas de la cohorte en publicaciones a la vista (ni borradas ni ocultas), con su cantidad; ver {@code CommunityTagRepository}. */
	List<TagCount> mostUsed(UUID cohortId, Pageable pageable);
}
