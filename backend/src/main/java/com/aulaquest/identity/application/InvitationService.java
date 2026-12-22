package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import com.aulaquest.administration.spi.ParameterKeys;
import com.aulaquest.administration.spi.Parameters;
import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.InvitationPolicy;
import com.aulaquest.identity.domain.OneTimeToken;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.SecretToken;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.OneTimeTokens;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.domain.port.PasswordHasher;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.mail.MailSender;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Invitar por correo. La cuenta nace acá, pendiente de email y con una clave que nadie conoce: la invitación es
 * la cuenta pendiente, y quien la recibe elige su clave con el enlace.
 */
@Service
public class InvitationService {

	private final Organizations organizations;
	private final Accounts accounts;
	private final OneTimeTokens tokens;
	private final Parameters parameters;
	private final MailSender mail;
	private final IdentitySettings settings;
	private final Clock clock;
	/**
	 * El BCrypt de un secreto que se descarta, para todas las cuentas pendientes: ninguna clave entra y el login
	 * tarda lo mismo que con cualquier otra cuenta.
	 */
	private final String unusableHash;

	public InvitationService(Organizations organizations, Accounts accounts, OneTimeTokens tokens,
			Parameters parameters, PasswordHasher passwordHasher, MailSender mail, IdentitySettings settings, Clock clock) {
		this.organizations = organizations;
		this.accounts = accounts;
		this.tokens = tokens;
		this.parameters = parameters;
		this.mail = mail;
		this.settings = settings;
		this.clock = clock;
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
		Role role = Arrays.stream(Role.values()).filter(candidate -> candidate.name().equals(roleName)).findFirst()
				.orElseThrow(() -> new ProblemException(ProblemType.VALIDATION_ERROR, "El rol no es válido."));
		InvitationPolicy.requireMayInvite(Role.valueOf(inviter.role()), role);
		String normalizedEmail = InvitationPolicy.normalizeEmail(email);
		requireAllowedDomain(normalizedEmail);
		Instant now = clock.instant();
		Account account = new Account(normalizedEmail, firstNames, lastNames, role, AccountStatus.PENDING_EMAIL,
				unusableHash, false, now);
		accounts.findByEmailAndDeactivatedAtIsNull(normalizedEmail).ifPresent(existing -> {
			throw alreadyExists(existing.status() == AccountStatus.PENDING_EMAIL);
		});
		save(account);

		Organization organization = organizations.findById(inviter.organizationId()).orElseThrow();
		String token = SecretToken.newValue();
		tokens.save(new OneTimeToken(organization.id(), account.id(), OneTimeToken.Purpose.ACTIVATION, token, now));
		// El enlace abre el front, no la API: un antivirus que visita los enlaces del correo no lo gasta.
		mail.send(IdentityMails.invitation(account, organization.name(),
				settings.frontUrl() + "/o/" + organization.slug() + "/activate?token=" + token));
		return AccountView.of(account);
	}

	private void requireAllowedDomain(String email) {
		if (!InvitationPolicy.isAllowedDomain(parameters.effective(ParameterKeys.EMAIL_DOMAINS, List.class), email)) {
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

	private static ProblemException alreadyExists(boolean pending) {
		return new ProblemException(ProblemType.CONFLICT, pending
				? "Ya hay una invitación pendiente para ese email: reenviala."
				: "Ya existe una cuenta con ese email.");
	}
}
