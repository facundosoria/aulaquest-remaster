package com.aulaquest.community.infrastructure;

import java.util.UUID;

import com.aulaquest.community.domain.Vote;
import com.aulaquest.community.domain.port.Votes;
import org.springframework.data.repository.Repository;

public interface CommunityVoteRepository extends Repository<Vote, UUID>, Votes {
}
