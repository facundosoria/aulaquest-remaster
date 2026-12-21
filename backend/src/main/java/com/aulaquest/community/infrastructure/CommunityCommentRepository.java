package com.aulaquest.community.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.Comment;
import com.aulaquest.community.domain.port.Comments;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface CommunityCommentRepository extends Repository<Comment, UUID>, Comments {

	/** Solo para {@link CommunityRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Comment> findForUpdateById(UUID id);
}
