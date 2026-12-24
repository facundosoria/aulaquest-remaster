package com.aulaquest.courses.infrastructure;

import com.aulaquest.courses.domain.InvitationNotice;
import com.aulaquest.courses.domain.port.InvitationNotices;
import org.springframework.data.repository.Repository;

public interface InvitationNoticeRepository extends Repository<InvitationNotice, String>, InvitationNotices {
}
