package com.aulaquest.platform.spi.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Lo que dan todos los módulos a cada rol, ya revisado. Se arma una vez, al arrancar: un permiso mal
 * formado o ajeno lanza {@link IllegalStateException} y la aplicación no levanta.
 */
public final class ModulePermissions {

	/** {@code modulo.entidad.accion}: minúsculas y dígitos, con guiones solo entre ellos. */
	private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*(\\.[a-z][a-z0-9]*(-[a-z0-9]+)*){2}");
	private static final String ROOT = "com.aulaquest.";

	private final Map<String, Set<String>> byRole;

	private ModulePermissions(Map<String, Set<String>> byRole) {
		this.byRole = byRole;
	}

	/**
	 * @param grants lo que declara cada módulo
	 * @param roles todos los roles que existen: se le pregunta a cada módulo por cada uno
	 */
	public static ModulePermissions of(Collection<? extends PermissionGrants> grants, Collection<String> roles) {
		List<String> problems = new ArrayList<>();
		Map<String, Set<String>> byRole = new HashMap<>();
		for (String role : roles) {
			Set<String> granted = new HashSet<>();
			for (PermissionGrants module : grants) {
				Set<String> declared = module.forRole(role);
				if (declared == null) {
					problems.add(module.getClass().getName() + " devuelve null para " + role);
					continue;
				}
				for (String permission : declared) {
					List<String> wrong = check(module.getClass(), permission);
					if (wrong.isEmpty()) {
						granted.add(permission);
					}
					problems.addAll(wrong);
				}
			}
			byRole.put(role, Set.copyOf(granted));
		}
		if (!problems.isEmpty()) {
			throw new IllegalStateException("Permisos mal declarados: " + String.join("; ", problems));
		}
		return new ModulePermissions(Map.copyOf(byRole));
	}

	/** Los permisos de ese rol en todos los módulos. Vacío para un rol que no se conocía al arrancar. */
	public Set<String> forRole(String role) {
		return byRole.getOrDefault(role, Set.of());
	}

	/** Qué tiene de malo un permiso declarado por esa clase; vacío si está bien. */
	static List<String> check(Class<?> declaredBy, String permission) {
		String module = moduleOf(declaredBy);
		if (module == null) {
			return List.of(declaredBy.getName() + " no está en un módulo de " + ROOT + "*");
		}
		if (permission == null || !NAME.matcher(permission).matches()) {
			return List.of("\"" + permission + "\" de " + declaredBy.getName() + " no sigue modulo.entidad.accion");
		}
		if (!permission.startsWith(module + ".")) {
			return List.of("\"" + permission + "\" de " + declaredBy.getName()
					+ " no es del módulo " + module + ": un módulo solo da permisos propios");
		}
		return List.of();
	}

	private static String moduleOf(Class<?> type) {
		String packageName = type.getPackageName();
		if (!packageName.startsWith(ROOT)) {
			return null;
		}
		return packageName.substring(ROOT.length()).split("\\.")[0];
	}
}
