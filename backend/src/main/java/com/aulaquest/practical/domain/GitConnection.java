package com.aulaquest.practical.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.practical.domain.rules.GitNames;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/**
 * La conexión de una organización con GitHub: una sola fila, con la instalación de la GitHub App. No guarda ningún
 * secreto. Desconectar la apaga; volver a conectar usa la misma fila. Si la cuenta nueva es otra y ya hay contenido,
 * no se puede: esa decisión necesita leer el contenido y es de quien conecta ({@link #isAccount}).
 */
@Entity
@Table(name = "practical_git_connection")
public class GitConnection {

	/** Una instalación de GitHub es de una sola organización. */
	public static final String INSTALLATION_CONSTRAINT = "practical_git_connection_installation_key";
	/** Una organización tiene como mucho una conexión. */
	public static final String ORGANIZATION_CONSTRAINT = "practical_git_connection_organization_key";

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private GitProvider provider;

	@Column(name = "account_login", nullable = false, length = 39)
	private String accountLogin;

	/** El id numérico de la cuenta en GitHub: es lo que la identifica, porque el nombre puede cambiar. */
	@Column(name = "account_id", nullable = false)
	private Long accountId;

	@Column(name = "installation_id", nullable = false)
	private long installationId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ConnectionStatus status;

	@Column(name = "connected_by", nullable = false)
	private UUID connectedBy;

	@Column(name = "connected_at", nullable = false)
	private Instant connectedAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected GitConnection() {
	}

	public GitConnection(String accountLogin, long installationId, UUID connectedBy, Instant now) {
		this.provider = GitProvider.GITHUB;
		connect(accountLogin, installationId, connectedBy, now);
	}

	/** Con el id de la cuenta: sin él no se puede guardar. */
	public GitConnection(long accountId, String accountLogin, long installationId, UUID connectedBy, Instant now) {
		this.provider = GitProvider.GITHUB;
		connect(accountId, accountLogin, installationId, connectedBy, now);
	}

	/** Conecta, o vuelve a conectar, y anota de qué cuenta es. */
	public void connect(long accountId, String accountLogin, long installationId, UUID connectedBy, Instant now) {
		if (accountId <= 0) {
			throw new IllegalArgumentException("El id de una cuenta es positivo.");
		}
		connect(accountLogin, installationId, connectedBy, now);
		this.accountId = accountId;
	}

	/** Conecta, o vuelve a conectar, con esa instalación, sin cambiar de qué cuenta es. */
	public void connect(String accountLogin, long installationId, UUID connectedBy, Instant now) {
		if (!GitNames.isAccount(accountLogin)) {
			throw new IllegalArgumentException("La cuenta no tiene la forma de una cuenta de GitHub.");
		}
		if (installationId <= 0) {
			throw new IllegalArgumentException("El id de una instalación es positivo.");
		}
		this.accountLogin = accountLogin;
		this.installationId = installationId;
		this.connectedBy = Objects.requireNonNull(connectedBy);
		this.connectedAt = Objects.requireNonNull(now);
		this.updatedAt = now;
		this.status = ConnectionStatus.ACTIVE;
	}

	/** Apaga la conexión; apagar una apagada no cambia nada. */
	public void disable(Instant now) {
		if (status == ConnectionStatus.ACTIVE) {
			this.status = ConnectionStatus.DISABLED;
			this.updatedAt = Objects.requireNonNull(now);
		}
	}

	public boolean isActive() {
		return status == ConnectionStatus.ACTIVE;
	}

	/** La misma cuenta de GitHub, que no distingue mayúsculas. */
	public boolean isAccount(String login) {
		return accountLogin.equalsIgnoreCase(login);
	}

	/** La misma cuenta de GitHub, por su id: aunque haya cambiado de nombre. */
	public boolean isAccount(long id) {
		return accountId != null && accountId == id;
	}

	public UUID id() {
		return id;
	}

	public GitProvider provider() {
		return provider;
	}

	public String accountLogin() {
		return accountLogin;
	}

	public long installationId() {
		return installationId;
	}

	public ConnectionStatus status() {
		return status;
	}

	public UUID connectedBy() {
		return connectedBy;
	}

	public Instant connectedAt() {
		return connectedAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
