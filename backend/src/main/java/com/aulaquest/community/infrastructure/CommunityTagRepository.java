package com.aulaquest.community.infrastructure;

import java.util.List;
import java.util.UUID;

import com.aulaquest.community.domain.Tag;
import com.aulaquest.community.domain.TagCount;
import com.aulaquest.community.domain.port.Tags;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface CommunityTagRepository extends Repository<Tag, UUID>, Tags {

	@Override
	@Query("""
			SELECT new com.aulaquest.community.domain.TagCount(t.name, count(pt))
			FROM CommunityPostTag pt JOIN CommunityTag t ON t.id = pt.tagId JOIN CommunityPost p ON p.id = pt.postId
			WHERE t.cohortId = :cohortId AND p.deleted = false AND p.hidden = false
			GROUP BY t.name
			ORDER BY count(pt) DESC, t.name""")
	List<TagCount> mostUsed(@Param("cohortId") UUID cohortId, Pageable pageable);
}
