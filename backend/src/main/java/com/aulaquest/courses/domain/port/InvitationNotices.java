package com.aulaquest.courses.domain.port;

import java.time.Instant;
import java.util.Optional;

import com.aulaquest.courses.domain.InvitationNotice;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** El contador de avisos por persona. */
public interface InvitationNotices {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<InvitationNotice> findForUpdateByKeyHash(String keyHash);

	InvitationNotice save(InvitationNotice notice);

	/** Las ventanas que ya vencieron. */
	@Modifying
	@Query("delete from InvitationNotice n where n.windowStartedAt <= :startedBefore")
	void forget(Instant startedBefore);
}
