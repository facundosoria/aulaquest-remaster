package com.aulaquest.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La organización y su primer administrador, para quien opera la instalación. No tiene endpoint: solo la llama el
 * comando del servidor.
 *
 * <p>Son dos transacciones: la que crea la organización y la que, con su fila tomada, hace el resto. Si se corta entre
 * las dos, repetir lo completa.
 */
@Service
public class FirstAdminService {

	public enum Outcome {
		/** No había ninguno pendiente: se creó, pendiente de activar. */
		CREATED,
		/** Ese correo ya estaba pendiente: enlace nuevo, el anterior murió. */
		LINK_REISSUED,
		/** Había uno pendiente con otro correo: se anuló y se creó este. */
		PENDING_REPLACED
	}

	/**
	 * @param cancelled los correos de los pendientes que se anularon
	 * @param link el enlace de activación: quien lo tiene elige la clave del administrador
	 */
	public record FirstAdmin(Outcome outcome, boolean organizationCreated, String email, String firstNames,
			String lastNames, List<String> cancelled, String link) {

		/** Sin el enlace ni los datos de la persona: registrar este record no tiene que escribirlos. */
		@Override
		public String toString() {
			return "FirstAdmin[" + outcome + "]";
		}
	}

	private final Organizations organizations;
	private final Accounts accounts;
	private final RowLocks locks;
	private final InvitationService invitations;
	private final Clock clock;
	private final TransactionTemplate write;

	public FirstAdminService(Organizations organizations, Accounts accounts, RowLocks locks,
			InvitationService invitations, Clock clock, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.accounts = accounts;
		this.locks = locks;
		this.invitations = invitations;
		this.clock = clock;
		this.write = new TransactionTemplate(transactions);
	}

	/** Se llama sin transacción abierta. Rechaza con {@link ProblemException} sin cambiar nada de lo que ya había. */
	public FirstAdmin create(String slug, String organizationName, String email, String firstNames,
			String lastNames) {
		// Todo lo que se puede rechazar sin mirar la base, antes de crear la organización.
		Organization requested = new Organization(slug, organizationName, clock.instant());
		String normalizedEmail = invitations.pendingAccount(email, firstNames, lastNames, Role.ADMIN, clock.instant())
				.email();

		Optional<UUID> existing = organizations.findBySlug(requested.slug()).map(Organization::id);
		boolean created = false;
		UUID found;
		if (existing.isPresent()) {
			found = existing.get();
		} else {
			try {
				found = write.execute(tx -> organizations
						.save(new Organization(requested.slug(), requested.name(), clock.instant())).id());
				created = true;
			} catch (DataIntegrityViolationException e) {
				// Otra alta la creó recién, o el nombre es de otra organización.
				found = organizations.findBySlug(requested.slug())
						.orElseThrow(() -> conflict("Ya existe otra organización con ese nombre.")).id();
			}
		}

		UUID organizationId = found;
		boolean organizationCreated = created;
		return TenantScope.call(organizationId, () -> write.execute(tx -> {
			Organization organization = locks.lockOrganization(organizationId).orElseThrow();
			if (!organization.isActive()) {
				throw conflict("La organización está suspendida.");
			}
			if (!organization.name().equals(requested.name())) {
				throw conflict("La organización " + organization.slug() + " ya existe con otro nombre: "
						+ organization.name());
			}
			invitations.requireAllowedDomain(normalizedEmail);

			// Cada una tomada antes de mirar su estado: se puede estar activando ahora.
			List<Account> admins = accounts.findByRoleAndDeactivatedAtIsNullOrderById(Role.ADMIN).stream()
					.flatMap(admin -> locks.lockAccount(admin.id()).stream())
					.filter(admin -> admin.status() != AccountStatus.DEACTIVATED)
					.toList();
			if (admins.stream().anyMatch(admin -> admin.status() != AccountStatus.PENDING_EMAIL)) {
				throw conflict("La organización ya tiene un administrador activo o suspendido.");
			}
			Optional<Account> sameEmail = accounts.findByEmailAndDeactivatedAtIsNull(normalizedEmail);
			if (sameEmail.filter(account -> account.role() != Role.ADMIN).isPresent()) {
				throw conflict("Ese correo ya es de una cuenta que no es de un administrador.");
			}
			List<Account> others = admins.stream().filter(admin -> !admin.email().equals(normalizedEmail)).toList();
			others.forEach(invitations::deactivatePending);

			Account account;
			String link;
			Outcome outcome;
			if (sameEmail.isPresent()) {
				account = sameEmail.get();
				link = invitations.replaceLink(organization, account);
				outcome = Outcome.LINK_REISSUED;
			} else {
				Instant now = clock.instant();
				account = invitations.pendingAccount(normalizedEmail, firstNames, lastNames, Role.ADMIN, now);
				link = invitations.invitePending(organization, account, now);
				outcome = others.isEmpty() ? Outcome.CREATED : Outcome.PENDING_REPLACED;
			}
			return new FirstAdmin(outcome, organizationCreated, account.email(), account.firstNames(),
					account.lastNames(), others.stream().map(Account::email).toList(), link);
		}));
	}

	private static ProblemException conflict(String detail) {
		return new ProblemException(ProblemType.CONFLICT, detail);
	}
}
