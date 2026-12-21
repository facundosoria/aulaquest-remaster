package com.aulaquest.chat.infrastructure;

import java.util.UUID;

import com.aulaquest.chat.domain.Block;
import com.aulaquest.chat.domain.port.Blocks;
import org.springframework.data.repository.Repository;

public interface ChatBlockRepository extends Repository<Block, UUID>, Blocks {
}
