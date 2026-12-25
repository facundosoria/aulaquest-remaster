package com.aulaquest.courses.domain;

import java.time.Duration;
import java.time.Instant;

import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Un lugar del tope de envío: un correo lo ocupa durante {@link #WINDOW}. Hay tantos como correos por minuto admite la
 * instalación (20, los siembra la migración), así que el tope vale con cualquier cantidad de instancias.
 */
@Entity
@Table(name = "courses_invitation_slot")
@GlobalEntity("El tope de envío es de toda la instalación: el proveedor de correo es uno solo.")
public class InvitationSlot {

	public static final Duration WINDOW = Duration.ofMinutes(1);
	/** Los lugares del 1 a este son primero del registro con código; el resto, primero del personal. */
	public static final int FOR_REGISTRATION = 5;

	@Id
	private int slot;

	@Column(name = "used_at")
	private Instant usedAt;

	protected InvitationSlot() {
	}

	public void use(Instant now) {
		this.usedAt = now;
	}
}
