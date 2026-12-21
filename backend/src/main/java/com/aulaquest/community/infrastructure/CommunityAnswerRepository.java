package com.aulaquest.community.infrastructure;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.Answer;
import com.aulaquest.community.domain.port.Answers;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface CommunityAnswerRepository extends Repository<Answer, UUID>, Answers {

	/** Solo para {@link CommunityRowLocking}, que relee la fila: si ya estaba cargada, esto no la relee. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Answer> findForUpdateById(UUID id);

	@Override
	@Query(value = """
			SELECT a FROM CommunityAnswer a
			WHERE a.postId = :postId AND a.deleted = false
			  AND (a.hidden = false OR :seesHidden = true OR a.authorId = :viewerId)
			ORDER BY CASE WHEN a.id = :acceptedId THEN 0 ELSE 1 END, a.score DESC, a.createdAt, a.id""",
			countQuery = """
			SELECT count(a) FROM CommunityAnswer a
			WHERE a.postId = :postId AND a.deleted = false
			  AND (a.hidden = false OR :seesHidden = true OR a.authorId = :viewerId)""")
	Page<Answer> findThread(@Param("postId") UUID postId, @Param("seesHidden") boolean seesHidden,
			@Param("viewerId") UUID viewerId, @Param("acceptedId") UUID acceptedId, Pageable pageable);
}
