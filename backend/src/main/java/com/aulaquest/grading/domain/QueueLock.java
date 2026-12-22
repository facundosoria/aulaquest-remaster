package com.aulaquest.grading.domain;

import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * La única fila del candado de la cola. Encolar y repartir la bloquean ({@code SELECT … FOR UPDATE}) antes de contar
 * o de elegir: así los cupos no se pasan con dos pedidos a la vez y dos workers no reciben el mismo trabajo. No tiene
 * datos: solo se bloquea.
 */
@Entity
@GlobalEntity("Es el candado de la cola de toda la instalación: el worker reparte entre todas las organizaciones.")
@Table(name = "grading_queue_lock")
public class QueueLock {

	public static final short ID = 1;

	@Id
	private Short id;

	protected QueueLock() {
	}

	public short id() {
		return id;
	}
}
