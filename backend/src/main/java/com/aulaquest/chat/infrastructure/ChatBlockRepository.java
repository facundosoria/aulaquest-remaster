package com.aulaquest.chat.infrastructure;

import java.util.List;
import java.util.UUID;

import com.aulaquest.chat.domain.Block;
import com.aulaquest.chat.domain.port.Blocks;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ChatBlockRepository extends Repository<Block, UUID>, Blocks {

	@Override
	@Query("""
			SELECT COUNT(b) > 0 FROM ChatBlock b
			WHERE (b.blockerId = :first AND b.blockedId = :second) OR (b.blockerId = :second AND b.blockedId = :first)""")
	boolean existsBetween(@Param("first") UUID first, @Param("second") UUID second);

	@Override
	@Query("SELECT b FROM ChatBlock b WHERE b.blockerId = :accountId OR b.blockedId = :accountId")
	List<Block> findInvolving(@Param("accountId") UUID accountId);
}
