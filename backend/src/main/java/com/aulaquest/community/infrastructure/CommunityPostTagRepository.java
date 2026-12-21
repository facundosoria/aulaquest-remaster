package com.aulaquest.community.infrastructure;

import com.aulaquest.community.domain.PostTag;
import com.aulaquest.community.domain.port.PostTags;
import org.springframework.data.repository.Repository;

public interface CommunityPostTagRepository extends Repository<PostTag, PostTag.Key>, PostTags {
}
