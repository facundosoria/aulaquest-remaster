package com.aulaquest.chat.infrastructure;

import org.springframework.data.repository.Repository;

import com.aulaquest.chat.domain.KeyUse;
import com.aulaquest.chat.domain.port.KeyUses;

public interface ChatKeyUseRepository extends Repository<KeyUse, String>, KeyUses {
}
