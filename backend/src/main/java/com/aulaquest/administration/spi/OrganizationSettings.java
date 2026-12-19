package com.aulaquest.administration.spi;

/**
 * Los ajustes vigentes de la organización del hilo ({@code TenantScope}): los que fijó o, si no
 * fijó ninguno, los de fábrica. Se preguntan en el momento.
 */
public interface OrganizationSettings {

	/** @throws IllegalStateException si el hilo no tiene organización: nunca devuelve los de otra */
	SettingsView current();
}
