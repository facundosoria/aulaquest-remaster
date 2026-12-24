package com.aulaquest.courses.infrastructure;

import com.aulaquest.courses.domain.InvitationSlot;
import com.aulaquest.courses.domain.port.InvitationSlots;
import org.springframework.data.repository.Repository;

public interface InvitationSlotRepository extends Repository<InvitationSlot, Integer>, InvitationSlots {
}
