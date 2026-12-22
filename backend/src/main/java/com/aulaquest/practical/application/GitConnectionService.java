package com.aulaquest.practical.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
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
 * <p>El callback es público. Además del {@code state} exige la cookie que se le dejó al navegador que pidió el enlace:
 * sin ella, un enlace pasado a otra persona terminaría conectando la cuenta de esa persona a la organización de quien
 * lo pidió. Un pedido sin la cookie correcta <b>no gasta el flujo</b>: así un tercero que conozca el {@code state} no
 * puede quemarle el enlace al legítimo, y como tampoco se habla con GitHub, el {@code code} de quien volvió no se usa.
 *
 * <p>Las transacciones son cortas y explícitas: <b>ninguna llamada a GitHub corre dentro de una</b>, y ninguna abre
 * otra adentro. Qué fila se bloquea:
 *
 * <ul>
 *   <li>{@link #requestConnection}: los flujos pendientes que anula; el índice único de un pendiente por organización
 *       decide entre dos pedidos a la vez (el que pierde recibe 409 {@code conflict}).</li>
 *   <li>{@link #complete}: primero el flujo, por el hash de su {@code state}, y se gasta ahí. Después de hablar con
 *       GitHub, otra vez el flujo y después la conexión; con las dos tomadas se vuelve a mirar quién lo pidió. Si hubo
 *       una desconexión o la conexión cambió desde que se gastó el {@code state}, esta ya no vale.</li>
 *   <li>{@link #disconnect}: los flujos de la última hora (el que un callback todavía puede estar terminando) y después
 *       la conexión, en el mismo orden que el callback.</li>
 * </ul>
 */
@Service
public class GitConnectionService {

	private static final Logger LOG = LoggerFactory.getLogger(GitConnectionService.class);
	private static final int SECRET_BYTES = 32;
	/** El {@code state} y la cookie que se emiten tienen 43 caracteres. */
	private static final int MAX_SECRET = 128;
	/** Muy por encima de lo que puede tardar un callback después del vencimiento de su flujo. */
	private static final Duration IN_FLIGHT = Duration.ofHours(1);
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
		String state = secret();
		String browser = secret();
		Instant expiresAt = transaction.execute(tx -> {
			annulPending(user.organizationId());
			return flows.saveAndFlush(new GitInstallFlow(user.organizationId(), hash(state), hash(browser),
					user.accountId(), now())).expiresAt();
		});
		return new ConnectionLink(gitHost.installationUrl(state), expiresAt, browser, GitInstallFlow.TTL);
	}

	/**
	 * El callback de GitHub. Lo que llega es de cualquiera: nada de eso sale en la respuesta, y este servicio no lo
	 * escribe en el log (la excepción: al chocar una instalación que ya es de otra organización, Hibernate anota su id).
	 * Una falla no prevista es {@code FAILED}, con la clase del error en el log.
	 *
	 * @param browser el valor de la cookie del flujo, o {@code null}
	 */
	public Completion complete(String state, String browser, String installationId, String code) {
		boolean spent = false;
		try {
			Optional<Claimed> claimed = claim(state, browser);
			if (claimed.isEmpty()) {
				return new Completion(CallbackResult.INVALID_STATE, false);
			}
			spent = true;
			return new Completion(TenantScope.call(claimed.get().organizationId(),
					() -> connect(claimed.get(), installationId, code)), true);
		} catch (RuntimeException e) {
			// Sin mensaje ni causa: pueden traer lo que mandó GitHub o el pedido.
			LOG.warn("No se pudo completar la conexión con GitHub: {}", e.getClass().getSimpleName());
			return new Completion(CallbackResult.FAILED, spent);
		}
	}

	public Optional<ConnectionDetails> connection() {
		return connections.findFirstBy()
				.map(connection -> new ConnectionDetails(connection.provider().name(), connection.status().name(),
						connection.accountLogin(), connection.installationId(), connection.connectedBy(),
						connection.connectedAt()));
	}

	/**
	 * Apaga la conexión, si hay, y deja sin efecto los flujos: ni un enlace de antes ni un callback que ya está
	 * hablando con GitHub la vuelven a prender, haya o no una conexión previa.
	 */
	public void disconnect(AuthenticatedUser user) {
		transaction.executeWithoutResult(tx -> {
			flows.findByOrganizationIdAndExpiresAtAfter(user.organizationId(), now().minus(IN_FLIGHT)).stream()
					.map(GitInstallFlow::stateHash).sorted()
					.forEach(stateHash -> locks.lockInstallFlow(stateHash).ifPresent(flow -> flow.revoke(now())));
			locks.lockConnection().ifPresent(connection -> connection.disable(now()));
		});
	}

	/** Gasta el {@code state}, una sola vez, antes de hablar con GitHub: también si después la conexión falla. */
	private Optional<Claimed> claim(String state, String browser) {
		if (!isSecret(state) || !isSecret(browser)) {
			return Optional.empty();
		}
		return transaction.execute(tx -> locks.lockInstallFlow(hash(state)).flatMap(flow -> {
			Instant now = now();
			if (!flow.isUsable(now) || !flow.isFromBrowser(hash(browser))) {
				return Optional.empty();
			}
			flow.consume(now);
			return Optional.of(new Claimed(flow.stateHash(), flow.organizationId(), flow.requestedBy(), now));
		}));
	}

	private static boolean isSecret(String value) {
		return value != null && !value.isEmpty() && value.length() <= MAX_SECRET;
	}

	private String secret() {
		byte[] bytes = new byte[SECRET_BYTES];
		random.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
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
		Optional<GitHost.AdministeredOrganization> account = gitHost.administeredOrganization(code, installation);
		if (account.isEmpty()) {
			return CallbackResult.NOT_AUTHORIZED;
		}
		try {
			return transaction.execute(tx -> save(claimed, installation, account.get()));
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

	private CallbackResult save(Claimed claimed, long installationId, GitHost.AdministeredOrganization account) {
		if (locks.lockInstallFlow(claimed.stateHash()).orElseThrow().isRevoked()) {
			return CallbackResult.INVALID_STATE;
		}
		Optional<GitConnection> current = locks.lockConnection();
		// Otra vez: mientras se hablaba con GitHub le pudieron sacar el permiso o suspender la organización.
		if (!requesterStillManages(claimed)) {
			return CallbackResult.NOT_AUTHORIZED;
		}
		Instant now = now();
		if (current.isPresent()) {
			if (current.get().updatedAt().isAfter(claimed.consumedAt())) {
				return CallbackResult.INVALID_STATE;
			}
			// Los repositorios ya creados son de la cuenta anterior.
			if (!current.get().isAccount(account.accountId()) && contents.existsByIdNotNull()) {
				return CallbackResult.ACCOUNT_MISMATCH;
			}
			current.get().connect(account.accountId(), account.login(), installationId, claimed.requestedBy(), now);
			connections.saveAndFlush(current.get());
		} else {
			connections.saveAndFlush(new GitConnection(account.accountId(), account.login(), installationId,
					claimed.requestedBy(), now));
		}
		return CallbackResult.CONNECTED;
	}

	/** Cada anulado se guarda antes de crear otro: Hibernate inserta antes de actualizar y chocaría con el índice. */
	private void annulPending(UUID organizationId) {
		flows.findByOrganizationIdAndConsumedAtIsNull(organizationId).stream().map(GitInstallFlow::stateHash).sorted()
				// Bloqueado y releído: guardar escribe la fila entera y pisaría lo que otro anotó mientras tanto.
				.forEach(stateHash -> locks.lockInstallFlow(stateHash).ifPresent(pending -> {
					pending.annul(now());
					flows.saveAndFlush(pending);
				}));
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

	/** @param stateSpent si este pedido gastó el flujo: entonces la cookie del navegador ya no sirve */
	public record Completion(CallbackResult result, boolean stateSpent) {
	}

	private record Claimed(String stateHash, UUID organizationId, UUID requestedBy, Instant consumedAt) {
	}
}
