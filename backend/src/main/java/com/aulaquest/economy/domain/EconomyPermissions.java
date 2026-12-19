package com.aulaquest.economy.domain;

/**
 * Los permisos de este módulo (cinco en vez de los dieciséis {@code accounting.*} del viejo,
 * {@code reg:1549-1662}). Qué rol trae cada uno lo dice {@code EconomyPermissionGrants}; en qué
 * cohorte vale, el papel ({@link EconomyAccess}).
 */
public final class EconomyPermissions {

	/** Ver la cuenta propia, sus movimientos y su inventario ({@code accounting.*-self.read}). */
	public static final String ACCOUNTS_SELF = "economy.accounts.self";
	/** Ver las cuentas (saldo y vidas) de una cohorte donde tiene papel ({@code accounting.accounts.read}). */
	public static final String ACCOUNTS_READ = "economy.accounts.read";
	/**
	 * Ver las cuentas de cualquier cohorte de la organización, y los movimientos y el inventario de un
	 * alumno ({@code accounting.coins.read}, {@code lives.read}, {@code inventory.read}).
	 */
	public static final String ACCOUNTS_READ_ALL = "economy.accounts.read-all";
	/** Dar o quitar monedas donde tiene papel con escritura ({@code accounting.coins.grant}). */
	public static final String GRANTS_WRITE = "economy.grants.write";
	/** Dar o quitar monedas en cualquier cohorte de la organización y anular cualquier ajuste. */
	public static final String GRANTS_WRITE_ALL = "economy.grants.write-all";

	private EconomyPermissions() {
	}
}
