package com.aulaquest.practical.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.OrganizationDirectory;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.practical.domain.GitConnection;
import com.aulaquest.practical.domain.GitInstallFlow;
import com.aulaquest.practical.domain.PracticalAccess;
import com.aulaquest.practical.domain.port.Contents;
import com.aulaquest.practical.domain.port.GitConnections;
import com.aulaquest.practical.domain.port.GitHost;
import com.aulaquest.practical.domain.port.GitInstallFlows;
import com.aulaquest.practical.domain.port.RowLocks;
import com.aulaquest.practical.spi.PracticalProblem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La conexión de la organización con GitHub: pedirla, volver de GitHub, verla y apagarla.
 *
 * <p>Las transacciones son cortas y explícitas: <b>ninguna llamada a GitHub corre dentro de una</b>, y ninguna abre
 * otra adentro. Qué fila se bloquea:
 *
 * <ul>
 *   <li>{@link #requestConnection}: ninguna; anular actualiza los flujos pendientes y el índice único de un pendiente
 *       por organización decide entre dos pedidos a la vez (el que pierde recibe 409 {@code conflict}).</li>
 *   <li>{@link #complete}: primero el flujo, por el hash de su {@code state}, y se gasta ahí; después de hablar con
 *       GitHub, la conexión. Si la conexión cambió desde que se gastó el {@code state} (otra conexión o una
 *       desconexión), esta ya no vale.</li>
 *   <li>{@link #disconnect}: la conexión.</li>
 * </ul>
 */
@Service
public class GitConnectionService {

	private static final Logger LOG = LoggerFactory.getLogger(GitConnectionService.class);
	private static final int STATE_BYTES = 32;
	/** El que se emite tiene 43 caracteres. */
	private static final int MAX_STATE = 128;
	private static final Pattern INSTALLATION_ID = Pattern.compile("[1-9][0-9]{0,18}");

	private final GitHost gitHost;
	private final GitConnections connections;
	private final GitInstallFlows flows;
	private final Contents contents;
	private final RowLocks locks;
	private final AccountDirectory accounts;
	private final OrganizationDirectory organizations;
	private final Clock clock;
	private final TransactionTemplate transaction;
	private final SecureRandom random = new SecureRandom();

	public GitConnectionService(GitHost gitHost, GitConnections connections, GitInstallFlows flows, Contents contents,
			RowLocks locks, AccountDirectory accounts, OrganizationDirectory organizations, Clock clock,
			PlatformTransactionManager transactions) {
		this.gitHost = gitHost;
		this.connections = connections;
		this.flows = flows;
		this.contents = contents;
		this.locks = locks;
		this.accounts = accounts;
		this.organizations = organizations;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Un flujo nuevo, que anula el pendiente. En la base queda solo el SHA-256 del {@code state}. */
	public ConnectionLink requestConnection(AuthenticatedUser user) {
		if (!gitHost.isConfigured()) {
			throw new ProblemException(PracticalProblem.GIT_NOT_CONFIGURED,
					"La instalación no tiene configurada la GitHub App.");
		}
		byte[] bytes = new byte[STATE_BYTES];
		random.nextBytes(bytes);
		String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		Instant expiresAt = transaction.execute(tx -> {
			annulPending(user.organizationId());
			return flows.saveAndFlush(new GitInstallFlow(user.organizationId(), hash(state), user.accountId(), now()))
					.expiresAt();
		});
		return new ConnectionLink(gitHost.installationUrl(state), expiresAt);
	}

	/**
	 * El callback de GitHub. Lo que llega es de cualquiera: nada de eso sale en la respuesta ni en el log, y una falla
	 * no prevista es {@code FAILED}, con la clase del error en el log.
	 */
	public CallbackResult complete(String state, String installationId, String code) {
		try {
			Optional<Claimed> claimed = claim(state);
			if (claimed.isEmpty()) {
				return CallbackResult.INVALID_STATE;
			}
			return TenantScope.call(claimed.get().organizationId(),
					() -> connect(claimed.get(), installationId, code));
		} catch (RuntimeException e) {
			// Sin mensaje ni causa: pueden traer lo que mandó GitHub o el pedido.
			LOG.warn("No se pudo completar la conexión con GitHub: {}", e.getClass().getSimpleName());
			return CallbackResult.FAILED;
		}
	}

	public Optional<ConnectionDetails> connection() {
		return connections.findFirstBy()
				.map(connection -> new ConnectionDetails(connection.provider().name(), connection.status().name(),
						connection.accountLogin(), connection.installationId(), connection.connectedBy(),
						connection.connectedAt()));
	}

	/** Apaga la conexión, si hay, y anula el flujo pendiente: un enlace de antes no vuelve a prenderla. */
	public void disconnect(AuthenticatedUser user) {
		transaction.executeWithoutResult(tx -> {
			locks.lockConnection().ifPresent(connection -> connection.disable(now()));
			annulPending(user.organizationId());
		});
	}

	/** Gasta el {@code state}, una sola vez, antes de hablar con GitHub: también si después la conexión falla. */
	private Optional<Claimed> claim(String state) {
		if (state == null || state.isEmpty() || state.length() > MAX_STATE) {
			return Optional.empty();
		}
		return transaction.execute(tx -> locks.lockInstallFlow(hash(state)).flatMap(flow -> {
			Instant now = now();
			if (!flow.isUsable(now)) {
				return Optional.empty();
			}
			flow.consume(now);
			return Optional.of(new Claimed(flow.organizationId(), flow.requestedBy(), now));
		}));
	}

	private CallbackResult connect(Claimed claimed, String installationId, String code) {
		if (installationId == null || !INSTALLATION_ID.matcher(installationId).matches()
				|| !requesterStillManages(claimed)) {
			return CallbackResult.NOT_AUTHORIZED;
		}
		long installation = Long.parseLong(installationId);
		Optional<GitHost.Installation> found = gitHost.installation(installation);
		if (found.isEmpty()) {
			return CallbackResult.NOT_AUTHORIZED;
		}
		if (!found.get().organization()) {
			// El motivo solo se le dice a quien ve esa instalación.
			return gitHost.userCanSeeInstallation(code, installation) ? CallbackResult.NOT_ORGANIZATION
					: CallbackResult.NOT_AUTHORIZED;
		}
		String login = found.get().accountLogin();
		if (!gitHost.userAdministersInstallation(code, installation, login)) {
			return CallbackResult.NOT_AUTHORIZED;
		}
		try {
			return transaction.execute(tx -> save(claimed, installation, login));
		} catch (DataIntegrityViolationException e) {
			if (UniqueKeys.violated(e, GitConnection.INSTALLATION_CONSTRAINT)) {
				return CallbackResult.ALREADY_CONNECTED;
			}
			throw e;
		}
	}

	/** El {@code state} está atado a quien lo pidió: si ya no puede administrar Git, no conecta. */
	private boolean requesterStillManages(Claimed claimed) {
		return organizations.activeIds().contains(claimed.organizationId())
				&& accounts.find(claimed.requestedBy())
						.filter(account -> account.isActive()
								&& PracticalAccess.canManageGit(PracticalAccess.permissionsOf(account.role())))
						.isPresent();
	}

	private CallbackResult save(Claimed claimed, long installationId, String login) {
		Optional<GitConnection> current = locks.lockConnection();
		Instant now = now();
		if (current.isPresent()) {
			if (current.get().updatedAt().isAfter(claimed.consumedAt())) {
				return CallbackResult.INVALID_STATE;
			}
			// Los repositorios ya creados son de la cuenta anterior.
			if (!current.get().isAccount(login) && contents.existsByIdNotNull()) {
				return CallbackResult.ACCOUNT_MISMATCH;
			}
			current.get().connect(login, installationId, claimed.requestedBy(), now);
			connections.saveAndFlush(current.get());
		} else {
			connections.saveAndFlush(new GitConnection(login, installationId, claimed.requestedBy(), now));
		}
		return CallbackResult.CONNECTED;
	}

	/** Cada anulado se guarda antes de crear otro: Hibernate inserta antes de actualizar y chocaría con el índice. */
	private void annulPending(UUID organizationId) {
		flows.findByOrganizationIdAndConsumedAtIsNull(organizationId).forEach(pending -> {
			pending.annul(now());
			flows.saveAndFlush(pending);
		});
	}

	/** A microsegundos, como la guarda la base: así se compara lo mismo antes y después de releer. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private static String hash(String state) {
		try {
			return HexFormat.of().formatHex(
					MessageDigest.getInstance("SHA-256").digest(state.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private record Claimed(UUID organizationId, UUID requestedBy, Instant consumedAt) {
	}
}
