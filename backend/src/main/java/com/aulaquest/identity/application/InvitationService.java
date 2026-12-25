package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.administration.spi.ParameterKeys;
import com.aulaquest.administration.spi.Parameters;
import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountChange;
import com.aulaquest.identity.domain.AccountManagementPolicy;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.InvitationPolicy;
import com.aulaquest.identity.domain.OneTimeToken;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.PasswordPolicy;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.SecretToken;
import com.aulaquest.identity.domain.TermsAcceptance;
import com.aulaquest.identity.domain.TermsVersion;
import com.aulaquest.identity.domain.port.AccountChanges;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.OneTimeTokens;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.domain.port.PasswordHasher;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.identity.domain.port.TermsAcceptances;
import com.aulaquest.identity.domain.port.TermsVersions;
import com.aulaquest.identity.spi.StudentInvitations;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.mail.MailSender;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Invitar por correo, reenviar, anular y activar. La cuenta nace al invitar, pendiente de email y con una clave que nadie conoce: la
 * invitación es la cuenta pendiente, y quien la recibe elige su clave con el enlace.
 */
@Service
public class InvitationService implements StudentInvitations {

	private static final Logger log = LoggerFactory.getLogger(InvitationService.class);

	private final Organizations organizations;
	private final Accounts accounts;
	private final AccountChanges changes;
	private final OneTimeTokens tokens;
	private final Parameters parameters;
	private final RowLocks locks;
	private final PasswordHasher passwordHasher;
	private final AttemptGuard attempts;
	private final MailSender mail;
	private final IdentitySettings settings;
	private final TermsVersions termsVersions;
	private final TermsAcceptances termsAcceptances;
	private final TermsSettings termsSettings;
	private final Clock clock;
	private final TransactionTemplate write;
	/**
	 * El BCrypt de un secreto que se descarta, para todas las cuentas pendientes: ninguna clave entra y el login
	 * tarda lo mismo que con cualquier otra cuenta.
	 */
	private final String unusableHash;

	public InvitationService(Organizations organizations, Accounts accounts, AccountChanges changes,
			OneTimeTokens tokens, Parameters parameters, RowLocks locks, PasswordHasher passwordHasher, AttemptGuard attempts, MailSender mail,
			IdentitySettings settings, TermsVersions termsVersions, TermsAcceptances termsAcceptances,
			TermsSettings termsSettings, Clock clock, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.accounts = accounts;
		this.changes = changes;
		this.tokens = tokens;
		this.parameters = parameters;
		this.locks = locks;
		this.passwordHasher = passwordHasher;
		this.attempts = attempts;
		this.mail = mail;
		this.settings = settings;
		this.termsVersions = termsVersions;
		this.termsAcceptances = termsAcceptances;
		this.termsSettings = termsSettings;
		if (!termsSettings.enforced()) {
			log.warn("La exigencia de los términos está apagada (aulaquest.identity.terms.enforced=false).");
		}
		this.clock = clock;
		this.write = new TransactionTemplate(transactions);
		this.unusableHash = passwordHasher.hash(SecretToken.newValue());
	}

	/**
	 * Crea la cuenta pendiente, su enlace y el correo, todo en una transacción. El token no vuelve a quien
	 * invita: solo va en el correo.
	 *
	 * @param roleName el nombre exacto de un {@link Role}
	 */
	@Transactional
	public AccountView invite(AuthenticatedUser inviter, String email, String firstNames, String lastNames,
			String roleName) {
		Role role = Role.named(roleName);
		InvitationPolicy.requireMayInvite(Role.valueOf(inviter.role()), role);
		String normalizedEmail = Account.normalizeEmail(email);
		requireAllowedDomain(normalizedEmail);
		Instant now = clock.instant();
		Account account = pendingAccount(normalizedEmail, firstNames, lastNames, role, now);
		accounts.findByEmailAndDeactivatedAtIsNull(normalizedEmail).ifPresent(existing -> {
			throw alreadyExists(existing.status() == AccountStatus.PENDING_EMAIL);
		});
		lastDeactivationOf(normalizedEmail).ifPresent(deactivation -> requireMayReinvite(inviter, deactivation));
		invitePending(organizations.findById(inviter.organizationId()).orElseThrow(), account, now);
		return AccountView.of(account);
	}

	/** Quién hizo la baja sale de la constancia; sin actor, la hizo un comando del servidor. */
	private void requireMayReinvite(AuthenticatedUser inviter, AccountChange deactivation) {
		Role deactivator = Optional.ofNullable(deactivation.actorId()).flatMap(accounts::findById).map(Account::role)
				.orElse(null);
		AccountManagementPolicy.requireMayReinvite(Role.valueOf(inviter.role()), deactivator);
	}

	@Override
	public List<Problem> problemsWith(String email, String firstNames, String lastNames) {
		return check().problemsWith(email, firstNames, lastNames);
	}

	@Override
	public Check check() {
		List<?> domains = parameters.effective(ParameterKeys.EMAIL_DOMAINS, List.class);
		return (email, firstNames, lastNames) -> Account.problemsWith(email, firstNames, lastNames, domains).stream()
				.map(problem -> new Problem(problem.field(), problem.code()))
				.toList();
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Result invite(String email, String firstNames, String lastNames) {
		return deliver(email, firstNames, lastNames, false).result();
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Delivery deliver(String email, String firstNames, String lastNames, boolean selfRequested) {
		UUID organizationId = TenantScope.current()
				.orElseThrow(() -> new IllegalStateException("No hay una organización en el hilo."));
		// Con la organización tomada, las invitaciones de este camino van de a una: la segunda ya ve la cuenta que
		// creó la primera, en vez de chocar con el índice único y arruinar la transacción de quien llama.
		Organization organization = locks.lockOrganization(organizationId).orElseThrow();
		if (!organization.isActive()) {
			return new Delivery(Result.BLOCKED, false);
		}
		if (!problemsWith(email, firstNames, lastNames).isEmpty()) {
			return new Delivery(Result.INVALID, false);
		}
		String normalizedEmail = Account.normalizeEmail(email);
		// Si la dieron de baja mientras se esperaba la fila, ya no es la cuenta viva de ese correo.
		Optional<Account> live = accounts.findByEmailAndDeactivatedAtIsNull(normalizedEmail)
				.flatMap(found -> locks.lockAccount(found.id()))
				.filter(account -> account.status() != AccountStatus.DEACTIVATED);
		if (live.isPresent()) {
			return inviteExisting(organization, live.get(),
					selfRequested ? AttemptLimit.REGISTRATION_RESEND : AttemptLimit.INVITATION_RESEND);
		}
		if (lastDeactivationOf(normalizedEmail).isPresent()) {
			return new Delivery(Result.BLOCKED, false);
		}
		Instant now = clock.instant();
		invitePending(organization, pendingAccount(normalizedEmail, firstNames, lastNames, Role.STUDENT, now), now);
		return new Delivery(Result.INVITED, true);
	}

	/** Con la cuenta tomada. */
	private Delivery inviteExisting(Organization organization, Account account, AttemptLimit resends) {
		if (account.status() == AccountStatus.SUSPENDED) {
			return new Delivery(Result.BLOCKED, false);
		}
		if (account.role() != Role.STUDENT) {
			return new Delivery(Result.NOT_A_STUDENT, false);
		}
		if (account.status() != AccountStatus.PENDING_EMAIL) {
			return new Delivery(Result.ALREADY_ACTIVE, false);
		}
		// El cupo del reenvío a mano, o el propio de quien se registra. Agotado no se manda nada y el último enlace sigue sirviendo.
		if (attempts.exceeded(organization.id(), resends, account.id().toString())) {
			return new Delivery(Result.INVITED, false);
		}
		replaceLink(organization, account);
		return new Delivery(Result.INVITED, true);
	}

	/**
	 * La última baja de una cuenta con ese correo, en la organización del hilo. Una invitación anulada también
	 * desactiva la cuenta, pero no deja esa constancia.
	 */
	private Optional<AccountChange> lastDeactivationOf(String email) {
		List<UUID> gone = accounts.findByEmailAndDeactivatedAtIsNotNull(email).stream().map(Account::id).toList();
		return gone.isEmpty() ? Optional.empty() : changes
				.findFirstByAccountIdInAndActionOrderByCreatedAtDesc(gone, AccountChange.Action.DEACTIVATED);
	}

	/** Una cuenta pendiente sin guardar. Rechaza el correo o los nombres que no pasan la lista. */
	Account pendingAccount(String email, String firstNames, String lastNames, Role role, Instant now) {
		return new Account(email, firstNames, lastNames, role, AccountStatus.PENDING_EMAIL, unusableHash, false, now);
	}

	/**
	 * Manda un enlace nuevo a una cuenta pendiente y anula el anterior. Tres cada 15 minutos por cuenta.
	 *
	 * <p>No es {@code @Transactional}: el intento se confirma aparte y queda contado aunque lo que sigue falle.
	 */
	public void resend(AuthenticatedUser inviter, UUID accountId) {
		// Antes de contar: quien no ve la cuenta o no puede invitar ese rol no le gasta el cupo.
		requireMayInvite(inviter, accounts.findById(accountId).orElseThrow(InvitationService::noSuchAccount));
		attempts.attempt(inviter.organizationId(), AttemptLimit.INVITATION_RESEND, accountId.toString());
		Organization organization = organizations.findById(inviter.organizationId()).orElseThrow();
		write.executeWithoutResult(tx -> {
			Account account = lockPending(inviter, accountId);
			requireAllowedDomain(account.email());
			replaceLink(organization, account);
		});
	}

	/** Desactiva una cuenta pendiente, con lo que libera su correo, y borra sus enlaces. */
	@Transactional
	public void cancel(AuthenticatedUser inviter, UUID accountId) {
		deactivatePending(lockPending(inviter, accountId));
	}

	/**
	 * La invitación que pide la propia persona con "olvidé mi clave". No falla ni avisa nada: si la cuenta ya no está
	 * pendiente o su dominio no está permitido, no manda. Se llama con la organización puesta en el hilo y después de
	 * contar el pedido.
	 */
	public void resendToOwner(Organization organization, UUID accountId) {
		write.executeWithoutResult(tx -> locks.lockAccount(accountId).ifPresentOrElse(account -> {
			if (account.status() == AccountStatus.PENDING_EMAIL && isAllowedDomain(account.email())) {
				replaceLink(organization, account);
			}
		}, // Si la borraron mientras se esperaba, la transacción ya no se puede confirmar: se descarta sin error.
				tx::setRollbackOnly));
	}

	/** La cuenta tomada, que quien pide puede invitar y que sigue pendiente. */
	private Account lockPending(AuthenticatedUser inviter, UUID accountId) {
		Account account = locks.lockAccount(accountId).orElseThrow(InvitationService::noSuchAccount);
		requireMayInvite(inviter, account);
		if (account.status() != AccountStatus.PENDING_EMAIL) {
			throw new ProblemException(ProblemType.CONFLICT, "La cuenta no está pendiente de activar.");
		}
		return account;
	}

	/** Con la cuenta tomada. */
	void deactivatePending(Account account) {
		account.deactivate(clock.instant());
		tokens.deleteByAccountIdAndPurpose(account.id(), OneTimeToken.Purpose.ACTIVATION);
	}

	/** Con la cuenta tomada: un solo enlace vivo, y la hora es la de después del bloqueo. */
	String replaceLink(Organization organization, Account account) {
		tokens.deleteByAccountIdAndPurpose(account.id(), OneTimeToken.Purpose.ACTIVATION);
		return sendLink(organization, account, clock.instant());
	}

	/** Guarda la cuenta pendiente y le manda su enlace, dentro de la transacción de quien llama. */
	String invitePending(Organization organization, Account account, Instant now) {
		save(account);
		return sendLink(organization, account, now);
	}

	/** Devuelve el enlace: solo el comando del primer administrador lo muestra. */
	private String sendLink(Organization organization, Account account, Instant now) {
		String token = SecretToken.newValue();
		tokens.save(new OneTimeToken(organization.id(), account.id(), OneTimeToken.Purpose.ACTIVATION, token, now));
		// El enlace abre el front, no la API: un antivirus que visita los enlaces del correo no lo gasta.
		String link = settings.frontUrl() + "/o/" + organization.slug() + "/activate?token=" + token;
		mail.send(IdentityMails.invitation(account, organization.name(), link));
		return link;
	}

	/**
	 * Activa la cuenta pendiente con la clave que elige la persona. No abre una sesión. Lo que se rechaza por la
	 * clave, por el dominio o por los términos no gasta el enlace.
	 *
	 * <p>Bloquea la cuenta y después el token, y decide con la hora de después de tener los dos.
	 *
	 * @param termsVersion la versión de los términos que aceptó, o {@code null}
	 * @throws ProblemException 409 {@code terms-outdated} si hay un texto publicado y no aceptó el vigente
	 */
	public void activate(String token, String password, Integer termsVersion) {
		// Vale igual para cualquier enlace: no dice nada del que se presentó.
		PasswordPolicy.problemWith(password).ifPresent(problem -> {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, problem);
		});
		String tokenHash = SecretToken.hash(token == null ? "" : token);
		// Sin bloquear: hace falta saber la organización y la cuenta, y no gastar BCrypt en un enlace que no sirve.
		OneTimeToken presented = tokens.findByTokenHash(tokenHash)
				.filter(candidate -> opens(candidate, clock.instant()))
				.orElseThrow(InvitationService::invalidLink);
		// Fuera de la transacción: es lento a propósito y no tiene que hacerlo con filas tomadas.
		String newHash = passwordHasher.hash(password);

		TenantScope.run(presented.organizationId(), () -> write.executeWithoutResult(tx -> {
			Account account = locks.lockAccount(presented.accountId()).orElseThrow(InvitationService::invalidLink);
			OneTimeToken link = locks.lockOneTimeToken(tokenHash).orElseThrow(InvitationService::invalidLink);
			Instant now = clock.instant();
			if (!opens(link, now) || account.status() != AccountStatus.PENDING_EMAIL) {
				throw invalidLink();
			}
			requireAllowedDomain(account.email());
			// Después del enlace: a uno que no sirve no se le dice nada de los términos.
			acceptTerms(account, termsVersion, now);
			link.use(now);
			account.changePassword(newHash);
			account.activate();
		}));
	}

	/** Guarda la constancia de la vigente. Sin ningún texto publicado no hay nada que aceptar. */
	private void acceptTerms(Account account, Integer number, Instant now) {
		TermsVersion current = termsVersions.findFirstByOrderByNumberDesc().orElse(null);
		if (current == null) {
			return;
		}
		if (number != null && number == current.number()) {
			termsAcceptances.save(new TermsAcceptance(account.id(), current, TermsAcceptance.Step.ACTIVATION, now));
		} else if (termsSettings.enforced()) {
			TermsAcceptanceService.requireCurrent(current, number);
		}
	}

	/** Si el token es un enlace de activación vivo de una organización que no está suspendida. */
	private boolean opens(OneTimeToken token, Instant now) {
		return token.isUsable(OneTimeToken.Purpose.ACTIVATION, now)
				&& organizations.findById(token.organizationId()).filter(Organization::isActive).isPresent();
	}

	private static void requireMayInvite(AuthenticatedUser inviter, Account invited) {
		InvitationPolicy.requireMayInvite(Role.valueOf(inviter.role()), invited.role());
	}

	private boolean isAllowedDomain(String email) {
		return InvitationPolicy.isAllowedDomain(parameters.effective(ParameterKeys.EMAIL_DOMAINS, List.class), email);
	}

	/** La regla de dominios para invitar, reenviar, activar y el primer administrador. */
	void requireAllowedDomain(String email) {
		if (!isAllowedDomain(email)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El correo no es de un dominio permitido por la organización.");
		}
	}

	/** El índice único decide entre dos invitaciones a la vez: la que llega segunda no deja nada. */
	private void save(Account account) {
		try {
			accounts.saveAndFlush(account);
		} catch (DataIntegrityViolationException e) {
			if (e.getCause() instanceof ConstraintViolationException violation
					&& "identity_account_email_key".equals(violation.getConstraintName())) {
				throw alreadyExists(false);
			}
			throw e;
		}
	}

	/** Una sola respuesta para usado, vencido, inventado, de otra cosa o de una organización suspendida. */
	private static ProblemException invalidLink() {
		return new ProblemException(ProblemType.INVALID_LINK, "El enlace ya se usó o venció. Pedí uno nuevo.");
	}

	private static ProblemException noSuchAccount() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa cuenta.");
	}

	private static ProblemException alreadyExists(boolean pending) {
		return new ProblemException(ProblemType.CONFLICT, pending
				? "Ya hay una invitación pendiente para ese email: reenviala."
				: "Ya existe una cuenta con ese email.");
	}
}
