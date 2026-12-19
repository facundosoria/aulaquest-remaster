package com.aulaquest.platform.spi.security;

import java.util.Set;

/**
 * Los permisos que un módulo da a cada rol. Cada módulo que tiene endpoints con
 * {@link RequirePermission} implementa esta interfaz una vez, como bean, y {@code identity} junta
 * todas al armar el usuario del pedido.
 *
 * <p>Un módulo solo da permisos propios: {@code modulo.entidad.accion}, con el nombre del paquete
 * del módulo que la implementa. Uno mal formado o con el prefijo de otro módulo hace fallar el
 * arranque ({@link ModulePermissions}).
 */
public interface PermissionGrants {

	/**
	 * @param role {@code "ADMIN"}, {@code "GESTOR"}, {@code "PROFESSOR"} o {@code "STUDENT"}
	 * @return los permisos de este módulo para ese rol; vacío si no le da ninguno
	 */
	Set<String> forRole(String role);
}
