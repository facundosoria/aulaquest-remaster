package com.aulaquest.chat.infrastructure;

import com.aulaquest.chat.domain.ReadState;
import com.aulaquest.chat.domain.port.ReadStates;
import org.springframework.data.repository.Repository;

public interface ChatReadStateRepository extends Repository<ReadState, ReadState.Key>, ReadStates {
}
