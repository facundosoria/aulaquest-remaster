package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.RefreshToken;
import com.aulaquest.identity.domain.Session;
import com.aulaquest.identity.domain.port.AccessTokens;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.domain.port.PasswordHasher;
import com.aulaquest.identity.domain.port.RefreshTokens;
import com.aulaquest.identity.domain.port.Sessions;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Entrar, renovar, salir y reconocer al usuario de un pedido.
 *
 * <p>Las transacciones se abren a mano y no con {@code @Transactional}: acá todavía no se sabe de
 * qué organización es el pedido, y la organización tiene que estar fijada antes de abrir la
 * transacción (ver {@link TenantScope}).
 */
@Service
public class SessionService {

	private static final String CLOSED_BY_LOGOUT = "LOGOUT";
	private static final String CLOSED_BY_REUSE = "REFRESH_REUSE";

	private final Organizations organizations;
	private final Accounts accounts;
	private final Sessions sessions;
	private final RefreshTokens refreshTokens;
	private final AccessTokens accessTokens;
	private final PasswordHasher passwordHasher;
	private final AttemptGuard attempts;
	private final SecondFactorService secondFactor;
	private final SessionIssuer sessionIssuer;
	private final IdentitySettings settings;
	private final Clock clock;
	private final TransactionTemplate write;
	private final TransactionTemplate read;
	/** Contra qué se compara la clave cuando el email no existe, para que tarde lo mismo que cuando existe. */
	private final String hashOfNoAccount;

	public SessionService(Organizations organizations, Accounts accounts, Sessions sessions,
			RefreshTokens refreshTokens, AccessTokens accessTokens, PasswordHasher passwordHasher,
			AttemptGuard attempts, SecondFactorService secondFactor, SessionIssuer sessionIssuer,
			IdentitySettings settings, Clock clock, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.accounts = accounts;
		this.sessions = sessions;
		this.refreshTokens = refreshTokens;
		this.accessTokens = accessTokens;
		this.passwordHasher = passwordHasher;
		this.attempts = attempts;
		this.secondFactor = secondFactor;
		this.sessionIssuer = sessionIssuer;
		this.settings = settings;
		this.clock = clock;
		this.write = new TransactionTemplate(transactions);
		this.read = new TransactionTemplate(transactions);
		this.read.setReadOnly(true);
		this.hashOfNoAccount = passwordHasher.hash(RefreshToken.newPlainToken());
	}

	public LoginResult login(String organizationSlug, String email, String password) {
		// Que no exista y que esté suspendida se responden igual: no se revela cuáles existen.
		Organization organization = organizations.findBySlug(lowercase(organizationSlug))
				.filter(Organization::isActive)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa organización."));
		// Se cuenta antes de mirar nada: también el intento contra un email que no existe.
		attempts.attempt(organization.id(), AttemptLimit.LOGIN, email);

		return TenantScope.call(organization.id(), () -> {
			Optional<Account> found = accounts.findByEmailAndDeactivatedAtIsNull(lowercase(email));
			// La clave se compara fuera de la transacción: BCrypt es lento a propósito y no tiene
			// por qué retener una conexión.
			boolean passwordMatches = passwordHasher.matches(password,
					found.map(Account::passwordHash).orElse(hashOfNoAccount));
			if (found.isEmpty() || !passwordMatches) {
				throw new ProblemException(ProblemType.INVALID_CREDENTIALS, "El email o la contraseña no son correctos.");
			}
			attempts.succeeded(organization.id(), AttemptLimit.LOGIN, email);
			// El estado se dice recién con la clave correcta: a quien no la sabe no se le revela nada.
			Account account = found.get();
			if (account.status() == AccountStatus.SUSPENDED) {
				throw new ProblemException(ProblemType.ACCOUNT_SUSPENDED, "La cuenta está suspendida.");
			}
			if (!account.status().canSignIn()) {
				throw new ProblemException(ProblemType.ACCOUNT_PENDING_ACTIVATION,
						"Falta activar la cuenta desde el correo que recibió.");
			}
			if (organization.requiresEmailSecondFactor(settings.secondFactor().emailEnabled())) {
				return new LoginResult.CodeRequired(secondFactor.challenge(organization, account));
			}
			return new LoginResult.SignedIn(write.execute(tx -> sessionIssuer.open(organization, account)));
		});
	}

	/** Cambia el token de renovación por uno nuevo y entrega otro token de acceso. */
	public IssuedSession refresh(String refreshToken) {
		Instant now = clock.instant();
		RefreshToken presented = find(refreshToken).orElseThrow(SessionService::closed);
		Session session = sessions.findById(presented.sessionId())
				.filter(candidate -> candidate.isOpen(now))
				.orElseThrow(SessionService::closed);

		// El cierre por reuso tiene que quedar guardado, así que el error se lanza después del commit.
		Optional<IssuedSession> renewed = TenantScope.call(session.organizationId(),
				() -> write.execute(tx -> rotate(presented, session, now)));
		return renewed.orElseThrow(SessionService::closed);
	}

	private Optional<IssuedSession> rotate(RefreshToken presented, Session session, Instant now) {
		if (presented.useAt(now, settings.refreshReuseGrace()) == RefreshToken.Use.REUSE) {
			sessions.revoke(session.id(), now, CLOSED_BY_REUSE);
			return Optional.empty();
		}
		Optional<Organization> organization = organizations.findById(session.organizationId())
				.filter(Organization::isActive);
		Optional<Account> account = accounts.findById(session.accountId())
				.filter(candidate -> candidate.status().canSignIn());
		if (organization.isEmpty() || account.isEmpty()
				|| sessions.renew(session.id(), now, now.plus(settings.refreshTtl())) == 0) {
			return Optional.empty();
		}
		refreshTokens.markUsed(presented.id(), now);
		// Uno más viejo que esto ya no detecta nada: su sesión, sin renovarse, habría vencido.
		refreshTokens.deleteCreatedBefore(session.id(), now.minus(settings.refreshTtl()));
		return Optional.of(sessionIssuer.issue(session.id(), organization.get(), account.get(), now));
	}

	/**
	 * Cierra la sesión del token de renovación y, si el pedido vino con un token de acceso válido,
	 * también la de ese. Salir dos veces, o sin sesión, no es un error.
	 */
	public void logout(String refreshToken, Optional<AuthenticatedUser> current) {
		Instant now = clock.instant();
		Optional<RefreshToken> presented = find(refreshToken);
		write.executeWithoutResult(tx -> {
			presented.ifPresent(token -> sessions.revoke(token.sessionId(), now, CLOSED_BY_LOGOUT));
			current.ifPresent(user -> sessions.revoke(user.sessionId(), now, CLOSED_BY_LOGOUT));
		});
	}

	/**
	 * Quién es el dueño de este token de acceso. La firma sola no alcanza: en cada pedido se mira
	 * que la sesión siga abierta y que la cuenta y la organización sigan activas.
	 */
	public Optional<VerifiedAccess> authenticate(String accessToken) {
		Instant now = clock.instant();
		return accessTokens.verify(accessToken, now).flatMap(claims ->
				TenantScope.call(claims.organizationId(), () -> read.execute(tx -> {
					boolean sessionOpen = sessions.findById(claims.sessionId())
							.filter(session -> session.isOpen(now)
									&& session.belongsTo(claims.organizationId(), claims.accountId()))
							.isPresent();
					boolean organizationActive = sessionOpen && organizations.findById(claims.organizationId())
							.filter(Organization::isActive).isPresent();
					if (!organizationActive) {
						return Optional.<VerifiedAccess>empty();
					}
					return accounts.findById(claims.accountId())
							.filter(account -> account.status().canSignIn())
							.map(account -> new VerifiedAccess(
									new AuthenticatedUser(account.id(), claims.organizationId(), claims.sessionId(),
											account.role().name(), sessionIssuer.permissionsOf(account.role()),
											account.mustChangePassword()),
									claims.expiresAt()));
				})));
	}

	/** Los datos de quien ya está dentro. */
	public SessionView current(AuthenticatedUser user) {
		return read.execute(tx -> {
			Organization organization = organizations.findById(user.organizationId()).orElseThrow(SessionService::closed);
			Account account = accounts.findById(user.accountId()).orElseThrow(SessionService::closed);
			return sessionIssuer.view(organization, account);
		});
	}

	private Optional<RefreshToken> find(String refreshToken) {
		if (refreshToken == null || refreshToken.isBlank()) {
			return Optional.empty();
		}
		return refreshTokens.findByTokenHash(RefreshToken.hash(refreshToken));
	}

	private static String lowercase(String value) {
		return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
	}

	private static ProblemException closed() {
		return new ProblemException(ProblemType.SESSION_CLOSED, "La sesión se cerró. Volvé a entrar.");
	}
}
