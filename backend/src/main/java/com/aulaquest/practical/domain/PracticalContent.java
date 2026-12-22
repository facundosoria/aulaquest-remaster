package com.aulaquest.practical.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.grading.spi.GradingProfile;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.practical.domain.rules.ContentRules.CheckedContent;
import com.aulaquest.practical.domain.rules.GitNames;
import com.aulaquest.practical.domain.rules.PlanSuite;
import com.aulaquest.practical.domain.rules.RunPlan;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/**
 * El contenido de un desafío práctico. Se arma con el contenido ya revisado, se verifica (quedan los commits de
 * {@code main} y {@code tests}) y al publicar se congela en esos dos commits: después no cambia más. Cambiarlo antes
 * de eso borra la verificación.
 */
@Entity
@Table(name = "practical_content")
public class PracticalContent {

	/** Un contenido por desafío. */
	public static final String CHALLENGE_CONSTRAINT = "practical_content_challenge_key";

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "challenge_id", nullable = false, updatable = false)
	private UUID challengeId;

	@Column(name = "template_owner", nullable = false, length = 39)
	private String templateOwner;

	@Column(name = "template_name", nullable = false, length = 100)
	private String templateName;

	@Convert(converter = ProfileConverter.class)
	@Column(nullable = false, length = 40)
	private GradingProfile profile;

	@Column(name = "timeout_seconds")
	private Integer timeoutSeconds;

	@Column(name = "memory_mb")
	private Integer memoryMb;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false)
	private String suites;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "verified_main_sha", length = 40)
	private String verifiedMainSha;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "verified_tests_sha", length = 40)
	private String verifiedTestsSha;

	@Column(name = "verified_at")
	private Instant verifiedAt;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "frozen_main_sha", length = 40)
	private String frozenMainSha;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "frozen_tests_sha", length = 40)
	private String frozenTestsSha;

	@Column(name = "frozen_at")
	private Instant frozenAt;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected PracticalContent() {
	}

	public PracticalContent(UUID challengeId, CheckedContent content, UUID updatedBy, Instant now) {
		this.challengeId = Objects.requireNonNull(challengeId);
		write(content, updatedBy, now);
	}

	/**
	 * Reemplaza el contenido. Si es igual al guardado no cambia nada (tampoco la verificación); si no, la verificación
	 * se borra.
	 *
	 * @throws ProblemException 409 si está congelado
	 */
	public void change(CheckedContent content, UUID updatedBy, Instant now) {
		requireNotFrozen();
		if (isSame(content)) {
			return;
		}
		write(content, updatedBy, now);
		this.verifiedMainSha = null;
		this.verifiedTestsSha = null;
		this.verifiedAt = null;
	}

	/**
	 * Anota los commits verificados en GitHub.
	 *
	 * @throws ProblemException 409 si está congelado
	 */
	public void verify(String mainSha, String testsSha, Instant now) {
		requireNotFrozen();
		if (!GitNames.isCommitSha(mainSha) || !GitNames.isCommitSha(testsSha)) {
			throw new IllegalArgumentException("Un commit son 40 hexadecimales en minúscula.");
		}
		this.verifiedMainSha = mainSha;
		this.verifiedTestsSha = testsSha;
		this.verifiedAt = Objects.requireNonNull(now);
	}

	/** Al publicar: los commits verificados quedan congelados. Congelar lo congelado no cambia nada. */
	public void freeze(Instant now) {
		if (isFrozen()) {
			return;
		}
		if (!isVerified()) {
			throw new IllegalStateException("No se congela un contenido sin verificar.");
		}
		this.frozenMainSha = verifiedMainSha;
		this.frozenTestsSha = verifiedTestsSha;
		this.frozenAt = Objects.requireNonNull(now);
	}

	public boolean isVerified() {
		return verifiedAt != null;
	}

	public boolean isFrozen() {
		return frozenAt != null;
	}

	private void requireNotFrozen() {
		if (isFrozen()) {
			throw new ProblemException(ProblemType.CONFLICT,
					"El contenido de un desafío publicado no se puede cambiar.");
		}
	}

	private boolean isSame(CheckedContent content) {
		return templateOwner.equals(content.templateOwner()) && templateName.equals(content.templateName())
				&& profile == content.profile() && Objects.equals(timeoutSeconds, content.timeoutSeconds())
				&& Objects.equals(memoryMb, content.memoryMb()) && suites().equals(content.suites());
	}

	private void write(CheckedContent content, UUID updatedBy, Instant now) {
		this.templateOwner = content.templateOwner();
		this.templateName = content.templateName();
		this.profile = content.profile();
		this.timeoutSeconds = content.timeoutSeconds();
		this.memoryMb = content.memoryMb();
		this.suites = RunPlan.suitesJson(content.suites());
		this.updatedBy = Objects.requireNonNull(updatedBy);
		this.updatedAt = Objects.requireNonNull(now);
	}

	public UUID id() {
		return id;
	}

	public UUID challengeId() {
		return challengeId;
	}

	public String templateOwner() {
		return templateOwner;
	}

	public String templateName() {
		return templateName;
	}

	public GradingProfile profile() {
		return profile;
	}

	/** {@code null} es el de por defecto del perfil. */
	public Integer timeoutSeconds() {
		return timeoutSeconds;
	}

	/** {@code null} es la de por defecto del perfil. */
	public Integer memoryMb() {
		return memoryMb;
	}

	public List<PlanSuite> suites() {
		return RunPlan.readSuites(suites);
	}

	public String verifiedMainSha() {
		return verifiedMainSha;
	}

	public String verifiedTestsSha() {
		return verifiedTestsSha;
	}

	public Instant verifiedAt() {
		return verifiedAt;
	}

	public String frozenMainSha() {
		return frozenMainSha;
	}

	public String frozenTestsSha() {
		return frozenTestsSha;
	}

	public Instant frozenAt() {
		return frozenAt;
	}

	public UUID updatedBy() {
		return updatedBy;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
