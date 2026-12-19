package com.aulaquest.identity.spi;

import java.util.List;
import java.util.UUID;

/**
 * Las organizaciones de la instalación, para lo que corre fuera de un pedido y recorre todas (por
 * ejemplo, la evaluación programada de alertas de {@code reporting}). Es global: no depende de la
 * organización del hilo.
 */
public interface OrganizationDirectory {

	/** Los ids de las organizaciones activas; una suspendida no está. */
	List<UUID> activeIds();
}
