package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.RefreshToken;
import com.aulaquest.identity.domain.Session;
import com.aulaquest.identity.domain.TermsRule;
import com.aulaquest.identity.domain.port.AccessTokens;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.domain.port.PasswordHasher;
import com.aulaquest.identity.domain.port.RefreshTokens;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.identity.domain.port.Sessions;
import com.aulaquest.identity.domain.port.TermsVersions;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

	private static final Logger log = LoggerFactory.getLogger(SessionService.class);
	private static final String CLOSED_BY_LOGOUT = "LOGOUT";
	private static final String CLOSED_BY_REUSE = "REFRESH_REUSE";

	private final Organizations organizations;
	private final Accounts accounts;
	private final Sessions sessions;
	private final RefreshTokens refreshTokens;
	private final RowLocks locks;
	private final CredentialLock credentials;
	private final AccessTokens accessTokens;
	private final PasswordHasher passwordHasher;
	private final AttemptGuard attempts;
	private final SecondFactorService secondFactor;
	private final SessionIssuer sessionIssuer;
	private final IdentitySettings settings;
	private final TermsVersions termsVersions;
	private final TermsSettings termsSettings;
	private final Clock clock;
	private final TransactionTemplate write;
	private final TransactionTemplate read;
	/** Contra qué se compara la clave cuando el email no existe, para que tarde lo mismo que cuando existe. */
	private final String hashOfNoAccount;

	public SessionService(Organizations organizations, Accounts accounts, Sessions sessions,
			RefreshTokens refreshTokens, RowLocks locks, CredentialLock credentials, AccessTokens accessTokens,
			PasswordHasher passwordHasher,
			AttemptGuard attempts, SecondFactorService secondFactor, SessionIssuer sessionIssuer,
			IdentitySettings settings, TermsVersions termsVersions, TermsSettings termsSettings, Clock clock,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.accounts = accounts;
		this.sessions = sessions;
		this.refreshTokens = refreshTokens;
		this.locks = locks;
		this.credentials = credentials;
		this.accessTokens = accessTokens;
		this.passwordHasher = passwordHasher;
		this.attempts = attempts;
		this.secondFactor = secondFactor;
		this.sessionIssuer = sessionIssuer;
		this.settings = settings;
		this.termsVersions = termsVersions;
		this.termsSettings = termsSettings;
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
				throw CredentialLock.wrongCredentials();
			}
			attempts.succeeded(organization.id(), AttemptLimit.LOGIN, email);
			// El estado se dice recién con la clave correcta: a quien no la sabe no se le revela nada.
			Account account = found.get();
			if (account.status() == AccountStatus.SUSPENDED) {
				throw CredentialLock.suspended();
			}
			if (!account.status().canSignIn()) {
				throw new ProblemException(ProblemType.ACCOUNT_PENDING_ACTIVATION,
						"Falta activar la cuenta desde el correo que recibió.");
			}
			if (organization.requiresEmailSecondFactor(settings.secondFactor().emailEnabled())) {
				return new LoginResult.CodeRequired(secondFactor.challenge(organization, account));
			}
			String compared = CredentialLock.fingerprintOf(account);
			return new LoginResult.SignedIn(write.execute(tx ->
					sessionIssuer.open(organization, credentials.lockToSignIn(account.id(), compared))));
		});
	}

	/** Cambia el token de renovación por uno nuevo y entrega otro token de acceso. */
	public IssuedSession refresh(String refreshToken) {
		// Sin bloqueo: para saber la organización antes de abrir la transacción. Lo que vale lo decide rotate.
		RefreshToken presented = find(refreshToken).orElseThrow(SessionService::closed);
		Session session = sessions.findById(presented.sessionId())
				.filter(candidate -> candidate.isOpen(clock.instant()))
				.orElseThrow(SessionService::closed);

		// El cierre por reuso tiene que quedar guardado, así que el error se lanza después del commit.
		Optional<IssuedSession> renewed = TenantScope.call(session.organizationId(),
				() -> write.execute(tx -> rotate(presented.id(), session)));
		return renewed.orElseThrow(SessionService::closed);
	}

	/**
	 * Decide con la sesión y el token releídos bajo bloqueo, y con la hora de después: dos renovaciones a la vez
	 * con el mismo token se ordenan y la segunda ve el uso de la primera (reuso dentro de la gracia, o fuera si
	 * esperó más que eso).
	 */
	private Optional<IssuedSession> rotate(UUID tokenId, Session session) {
		Optional<Session> open = locks.lockSession(session.id());
		Optional<RefreshToken> presented = locks.lockRefreshToken(tokenId);
		Instant now = clock.instant();
		if (open.isEmpty() || presented.isEmpty() || !open.get().isOpen(now)) {
			return Optional.empty();
		}
		if (presented.get().useAt(now, settings.refreshReuseGrace()) == RefreshToken.Use.REUSE) {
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
		// Bajo el bloqueo: si es el primer uso lo marca; si no, deja la hora del primero.
		refreshTokens.markUsed(tokenId, now);
		// Uno más viejo que esto ya no detecta nada: su sesión, sin renovarse, habría vencido.
		refreshTokens.deleteCreatedBefore(session.id(), now.minus(settings.refreshTtl()));
		return Optional.of(sessionIssuer.issue(session.id(), organization.get(), account.get(), now));
	}

	/**
	 * Cierra la sesión del token de renovación y, si el pedido vino con un token de acceso válido,
	 * también la de ese. Salir dos veces, o sin sesión, no es un error.
	 */
	public void logout(String refreshToken, Optional<AuthenticatedUser> current) {
		Optional<RefreshToken> presented = find(refreshToken);
		// Las sesiones en orden de id, bloqueadas antes de tomar la hora: si una renovación tiene la fila, se
		// cierra con la hora de después de esperarla.
		SortedSet<UUID> toClose = new TreeSet<>();
		presented.ifPresent(token -> toClose.add(token.sessionId()));
		current.ifPresent(user -> toClose.add(user.sessionId()));
		write.executeWithoutResult(tx -> {
			toClose.forEach(locks::lockSession);
			Instant now = clock.instant();
			toClose.forEach(id -> sessions.revoke(id, now, CLOSED_BY_LOGOUT));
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
											account.mustChangePassword(), blockedByTerms(account.id(), now)),
									claims.expiresAt()));
				})));
	}

	/** Los datos de quien ya está dentro. */
	public SessionView current(AuthenticatedUser user) {
		SessionView view = read.execute(tx -> {
			Organization organization = organizations.findById(user.organizationId()).orElseThrow(SessionService::closed);
			Account account = accounts.findById(user.accountId()).orElseThrow(SessionService::closed);
			return sessionIssuer.view(organization, account);
		});
		return new SessionView(view.account(), view.organization(), view.permissions(), termsToShow(user.accountId()));
	}

	/**
	 * Lo que falta aceptar, para los datos propios. Si no se puede leer, van sin ese dato: la pantalla tiene que poder
	 * arrancar, sobre todo con la exigencia apagada por una falla. En su propia transacción, para que el error no se
	 * lleve puesto lo demás.
	 */
	private TermsRule.Pending termsToShow(UUID accountId) {
		try {
			return read.execute(tx -> pendingTerms(accountId, clock.instant()).orElse(null));
		} catch (RuntimeException e) {
			log.warn("No se pudo leer qué falta aceptar de los términos: {}", e.getClass().getName());
			return null;
		}
	}

	/** Con la exigencia apagada no se pregunta: nadie queda frenado. */
	private boolean blockedByTerms(UUID accountId, Instant now) {
		return termsSettings.enforced() && pendingTerms(accountId, now).filter(TermsRule.Pending::blocking).isPresent();
	}

	private Optional<TermsRule.Pending> pendingTerms(UUID accountId, Instant now) {
		TermsVersions.Missing missing = termsVersions.missingFor(accountId);
		return TermsRule.pending(missing.getLatest(), missing.getRequiredFrom(), termsSettings.enforced(), now);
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
