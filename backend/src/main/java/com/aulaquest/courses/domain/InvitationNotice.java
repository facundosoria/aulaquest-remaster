package com.aulaquest.courses.domain;

import java.time.Duration;
import java.time.Instant;

import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Los avisos que recibió una persona en la ventana: como mucho {@link #MAX} cada {@link #WINDOW}, la cargue quien la
 * cargue y en las cohortes que sean. Se reconoce por una huella de la organización y el correo.
 */
@Entity
@Table(name = "courses_invitation_notice")
@GlobalEntity("La clave es una huella de la organización y el correo: no guarda datos y se limpia sola.")
public class InvitationNotice {

	public static final int MAX = 3;
	public static final Duration WINDOW = Duration.ofMinutes(15);

	@Id
	@Column(name = "key_hash")
	private String keyHash;

	@Version
	private Long version;

	@Column(name = "window_started_at")
	private Instant windowStartedAt;

	private int sent;

	protected InvitationNotice() {
	}

	public InvitationNotice(String keyHash, Instant now) {
		this.keyHash = keyHash;
		this.windowStartedAt = now;
	}

	/** Cuenta un aviso más, si todavía entra. */
	public boolean allow(Instant now) {
		if (!now.isBefore(windowStartedAt.plus(WINDOW))) {
			windowStartedAt = now;
			sent = 0;
		}
		if (sent >= MAX) {
			return false;
		}
		sent++;
		return true;
	}
}
