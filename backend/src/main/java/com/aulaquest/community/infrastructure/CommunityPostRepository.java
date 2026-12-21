package com.aulaquest.community.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.port.Posts;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface CommunityPostRepository extends Repository<Post, UUID>, Posts {

	/** Solo para {@link CommunityRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Post> findForUpdateById(UUID id);

	/** Ídem, tomada para compartir. */
	@Lock(LockModeType.PESSIMISTIC_READ)
	Optional<Post> findSharedById(UUID id);
}
