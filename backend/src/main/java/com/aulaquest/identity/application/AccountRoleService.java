package com.aulaquest.identity.application;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountChange;
import com.aulaquest.identity.domain.AccountManagementPolicy;
import com.aulaquest.identity.domain.OneTimeToken;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.port.AccountChanges;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.OneTimeTokens;
import com.aulaquest.identity.domain.port.RowLocks;
import com.aulaquest.identity.domain.port.Sessions;
import com.aulaquest.identity.spi.RoleCommitments;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cambiar el rol de una cuenta. Los permisos salen del rol en cada pedido; además se cierran sus sesiones. */
@Service
public class AccountRoleService {

	private static final String CLOSED_BY_ROLE_CHANGE = "ROLE_CHANGED";

	private final ManagedAccounts managed;
	private final Accounts accounts;
	private final Sessions sessions;
	private final OneTimeTokens tokens;
	private final RowLocks locks;
	private final AccountChanges changes;
	private final List<RoleCommitments> commitments;
	private final Clock clock;

	public AccountRoleService(ManagedAccounts managed, Accounts accounts, Sessions sessions, OneTimeTokens tokens, RowLocks locks,
			AccountChanges changes, List<RoleCommitments> commitments, Clock clock) {
		this.managed = managed;
		this.accounts = accounts;
		this.sessions = sessions;
		this.tokens = tokens;
		this.locks = locks;
		this.changes = changes;
		this.commitments = commitments;
		this.clock = clock;
	}

	/** @param roleName el nombre exacto de un {@link Role}; el rol que ya tiene no cambia nada */
	@Transactional
	public AccountView change(AuthenticatedUser actor, UUID accountId, String roleName) {
		Role role = Role.named(roleName);
		Account account = managed.lock(actor, accountId);
		// Además de sobre quién, a qué rol: el gestor no hace administradores ni alumnos.
		AccountManagementPolicy.requireMayManage(
				accounts.findById(actor.accountId()).orElseThrow().role(), role);
		Role before = account.role();
		if (before == role) {
			return AccountView.of(account);
		}
		account.changeRole(role);
		commitments.stream().map(holder -> holder.holdingRoleOf(accountId)).flatMap(Optional::stream).findFirst()
				.ifPresent(reason -> {
					throw new ProblemException(ProblemType.CONFLICT, reason);
				});
		tokens.deleteByAccountIdAndPurpose(accountId, OneTimeToken.Purpose.ADMIN_RECOVERY);
		locks.lockOpenSessionsOf(accountId);
		sessions.revokeAllOf(accountId, clock.instant(), CLOSED_BY_ROLE_CHANGE);
		changes.save(new AccountChange(actor.accountId(), accountId, AccountChange.Action.ROLE_CHANGED, before.name(),
				role.name(), clock.instant()));
		return AccountView.of(account);
	}
}
