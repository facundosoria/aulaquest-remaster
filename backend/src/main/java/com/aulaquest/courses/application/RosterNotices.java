package com.aulaquest.courses.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import com.aulaquest.courses.domain.InvitationNotice;
import com.aulaquest.courses.domain.port.InvitationNotices;
import org.springframework.stereotype.Component;

/** El tope de avisos por persona. Se llama con la transacción del envío abierta. */
@Component
class RosterNotices {

	private final InvitationNotices notices;

	RosterNotices(InvitationNotices notices) {
		this.notices = notices;
	}

	/** Toma el contador de esa persona y cuenta el aviso, si todavía entra. */
	boolean allow(UUID organizationId, String email, Instant now) {
		String key = hash(organizationId + " " + email);
		InvitationNotice notice = notices.findForUpdateByKeyHash(key)
				.orElseGet(() -> notices.save(new InvitationNotice(key, now)));
		return notice.allow(now);
	}

	void forgetExpired(Instant now) {
		notices.forget(now.minus(InvitationNotice.WINDOW));
	}

	private static String hash(String value) {
		try {
			return HexFormat.of()
					.formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
