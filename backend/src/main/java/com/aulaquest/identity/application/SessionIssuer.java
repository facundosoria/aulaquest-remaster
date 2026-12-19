package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.IdentityPermissions;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.RefreshToken;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.Session;
import com.aulaquest.identity.domain.port.AccessTokens;
import com.aulaquest.identity.domain.port.RefreshTokens;
import com.aulaquest.identity.domain.port.Sessions;
import com.aulaquest.platform.spi.security.ModulePermissions;
import com.aulaquest.platform.spi.security.PermissionGrants;
import org.springframework.stereotype.Service;

/**
 * Abre una sesión y entrega sus dos tokens. Lo usan las dos formas de terminar de entrar: con la
 * clave sola, o con la clave y el código del correo. Corre dentro de la transacción de quien llama.
 */
@Service
class SessionIssuer {

	private final Sessions sessions;
	private final RefreshTokens refreshTokens;
	private final AccessTokens accessTokens;
	private final IdentitySettings settings;
	private final Clock clock;
	private final ModulePermissions modulePermissions;

	/**
	 * @param grants los permisos que declara cada módulo. Se revisan acá, al arrancar: uno mal
	 *     declarado no deja levantar la aplicación
	 */
	SessionIssuer(Sessions sessions, RefreshTokens refreshTokens, AccessTokens accessTokens,
			IdentitySettings settings, Clock clock, List<PermissionGrants> grants) {
		this.sessions = sessions;
		this.refreshTokens = refreshTokens;
		this.accessTokens = accessTokens;
		this.settings = settings;
		this.clock = clock;
		this.modulePermissions = withIdentity(grants, IdentityPermissions::of);
	}

	/**
	 * Los permisos de {@code identity} pasan por la misma revisión que los de los demás módulos: se
	 * declaran desde este paquete, así que tienen que empezar con {@code identity.}.
	 */
	static ModulePermissions withIdentity(List<PermissionGrants> grants, Function<Role, Set<String>> identity) {
		List<PermissionGrants> all = new ArrayList<>(grants);
		all.add(new IdentityGrants(identity));
		return ModulePermissions.of(all, Arrays.stream(Role.values()).map(Role::name).toList());
	}

	private record IdentityGrants(Function<Role, Set<String>> identity) implements PermissionGrants {

		@Override
		public Set<String> forRole(String role) {
			return identity.apply(Role.valueOf(role));
		}
	}

	IssuedSession open(Organization organization, Account account) {
		Instant now = clock.instant();
		Session session = sessions.save(
				new Session(organization.id(), account.id(), now, now.plus(settings.refreshTtl())));
		return issue(session.id(), organization, account, now);
	}

	/** Tokens nuevos para una sesión que ya existe. */
	IssuedSession issue(UUID sessionId, Organization organization, Account account, Instant now) {
		String refreshToken = RefreshToken.newPlainToken();
		refreshTokens.save(new RefreshToken(sessionId, refreshToken, now));
		// El vencimiento viaja en el token en segundos: se informa el mismo valor.
		Instant accessExpiresAt = now.plus(settings.accessTtl()).truncatedTo(ChronoUnit.SECONDS);
		String accessToken = accessTokens.issue(
				new AccessTokens.Claims(account.id(), organization.id(), sessionId, accessExpiresAt));
		return new IssuedSession(view(organization, account), accessToken, accessExpiresAt, refreshToken);
	}

	SessionView view(Organization organization, Account account) {
		return new SessionView(AccountView.of(account), OrganizationView.of(organization),
				permissionsOf(account.role()));
	}

	/** Los de {@code identity} más los que dan los demás módulos a ese rol, ya revisados. */
	Set<String> permissionsOf(Role role) {
		return modulePermissions.forRole(role.name());
	}
}
