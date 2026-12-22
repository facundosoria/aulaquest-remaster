package com.aulaquest.identity.domain;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;

/**
 * Las reglas de una invitación: quién invita a quién y con qué correo. Invitar, reenviar y anular pasan por
 * {@link #requireMayInvite}: es el único lugar donde se decide, y lo que no está en la lista no se puede.
 */
public final class InvitationPolicy {

	private static final Map<Role, Set<Role>> MAY_INVITE = Map.of(
			Role.ADMIN, EnumSet.of(Role.ADMIN, Role.GESTOR, Role.PROFESSOR, Role.STUDENT),
			Role.GESTOR, EnumSet.of(Role.GESTOR, Role.PROFESSOR, Role.STUDENT));

	private InvitationPolicy() {
	}

	public static boolean mayInvite(Role inviter, Role invited) {
		return inviter != null && invited != null && MAY_INVITE.getOrDefault(inviter, Set.of()).contains(invited);
	}

	public static void requireMayInvite(Role inviter, Role invited) {
		if (!mayInvite(inviter, invited)) {
			throw new ProblemException(ProblemType.FORBIDDEN, "Su rol no puede invitar una cuenta de ese rol.");
		}
	}

	/** El correo de una invitación, normalizado: el de cualquier cuenta y además con una sola {@code @}. */
	public static String normalizeEmail(String email) {
		String normalized = Account.normalizeEmail(email);
		int at = normalized.indexOf('@');
		if (at != normalized.lastIndexOf('@') || at == normalized.length() - 1) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El email no es válido.");
		}
		return normalized;
	}

	/**
	 * Si el correo es de un dominio permitido ({@code PAR-26}). Sin dominios cargados vale cualquiera; con
	 * dominios, el del correo tiene que ser exactamente uno (un subdominio no alcanza).
	 *
	 * @param domains los de la organización; se comparan en minúsculas y sin la {@code @} de adelante
	 * @param email ya normalizado por {@link #normalizeEmail}
	 */
	public static boolean isAllowedDomain(List<?> domains, String email) {
		List<String> allowed = domains.stream()
				.map(domain -> String.valueOf(domain).strip().toLowerCase(Locale.ROOT))
				.map(domain -> domain.startsWith("@") ? domain.substring(1) : domain)
				.filter(domain -> !domain.isEmpty())
				.toList();
		return allowed.isEmpty() || allowed.contains(email.substring(email.indexOf('@') + 1));
	}
}
