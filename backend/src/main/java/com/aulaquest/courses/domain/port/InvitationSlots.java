package com.aulaquest.courses.domain.port;

import java.time.Instant;
import java.util.List;

import com.aulaquest.courses.domain.InvitationSlot;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

/** Los lugares del tope de envío, de toda la instalación. */
public interface InvitationSlots {

	@Query("select count(s) from InvitationSlot s where s.usedAt is null or s.usedAt <= :freeSince")
	long countFree(Instant freeSince);

	/**
	 * Un lugar libre hasta {@code last}, el de número más bajo, bloqueado; el que otro tiene tomado se saltea
	 * ({@code -2}: {@code SKIP LOCKED}).
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("select s from InvitationSlot s where (s.usedAt is null or s.usedAt <= :freeSince) and s.slot <= :last"
			+ " order by s.slot")
	List<InvitationSlot> lockFreeUpTo(Instant freeSince, int last, Limit limit);

	/** Como {@link #lockFreeUpTo}, desde {@code first} y el de número más alto: así los del registro quedan libres. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("select s from InvitationSlot s where (s.usedAt is null or s.usedAt <= :freeSince) and s.slot >= :first"
			+ " order by s.slot desc")
	List<InvitationSlot> lockFreeFrom(Instant freeSince, int first, Limit limit);
}
