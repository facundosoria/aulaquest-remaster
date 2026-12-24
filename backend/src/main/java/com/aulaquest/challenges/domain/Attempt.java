package com.aulaquest.challenges.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.challenges.domain.rules.AttemptExpiry;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ClosedBy;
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
 * Un intento de un alumno en un desafío, fijado a la versión que estaba publicada al abrirlo. Abierto,
 * corregido o cancelado ({@code PLAN.md} §11 n.º 137): se cierra una sola vez. Las monedas y la XP que
 * puede ganar se congelan al abrirlo (si las cobra se decide al cerrarlo), y también su tipo: uno de recuperación ({@code roadmap/T7}) no pone vida,
 * no paga ni da XP, y aprobado devuelve una vida.
 *
 * <p>Abierto puede estar <b>en corrección</b> ({@code practical/T1}): se entregó o venció y el contenido todavía no
 * tiene la nota. Sigue {@code OPEN}, con la hora del pedido y quién lo iba a cerrar anotados; ya no se escribe en
 * él ni vence, y se cierra con ese {@code closedBy}. Al cerrarse, las dos anotaciones quedan vacías.
 */
@Entity(name = "ChallengeAttempt")
@Table(name = "challenges_attempt")
public class Attempt {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "challenge_id", nullable = false, updatable = false)
	private UUID challengeId;

	@Column(name = "version_id", nullable = false, updatable = false)
	private UUID versionId;

	@Column(name = "cohort_id", nullable = false, updatable = false)
	private UUID cohortId;

	@Column(name = "student_id", nullable = false, updatable = false)
	private UUID studentId;

	@Column(nullable = false, updatable = false)
	private int number;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private AttemptStatus status;

	@Column(name = "life_at_stake", nullable = false, updatable = false)
	private boolean lifeAtStake;

	@Column(name = "opened_at", nullable = false, updatable = false)
	private Instant openedAt;

	@Column(name = "expires_at", updatable = false)
	private Instant expiresAt;

	@Column(name = "closed_at")
	private Instant closedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "closed_by", length = 20)
	private ClosedBy closedBy;

	@Column(precision = 5, scale = 2)
	private BigDecimal score;

	private Boolean passed;

	@Column(name = "reward_coins", nullable = false, updatable = false)
	private int rewardCoins;

	@Column(name = "reward_xp_max", nullable = false, updatable = false)
	private int rewardXpMax;

	@Column(name = "rewards_suppressed", nullable = false)
	private boolean rewardsSuppressed;

	@Column(name = "coins_awarded")
	private Integer coinsAwarded;

	@Column(name = "xp_awarded")
	private Integer xpAwarded;

	@Column(name = "life_lost")
	private Boolean lifeLost;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 10)
	private AttemptKind kind;

	@Column(name = "life_recovered")
	private Boolean lifeRecovered;

	@Column(name = "grading_requested_at")
	private Instant gradingRequestedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "grading_requested_by", length = 20)
	private ClosedBy gradingRequestedBy;

	/** Cuántas veces se revisó su nota. */
	@Column(nullable = false)
	private int revision;

	/** Lo que no se le pudo sacar porque el alumno ya lo había gastado. */
	@Column(name = "unrecovered_coins", nullable = false, precision = 12, scale = 2)
	private BigDecimal unrecoveredCoins = BigDecimal.ZERO;

	@Column(name = "annulled_at")
	private Instant annulledAt;

	@Column(name = "annulled_by")
	private UUID annulledBy;

	protected Attempt() {
	}

	/** Un intento {@link AttemptKind#NORMAL}. */
	public Attempt(UUID challengeId, UUID versionId, UUID cohortId, UUID studentId, int number, boolean lifeAtStake,
			Instant openedAt, Instant expiresAt, int rewardCoins, int rewardXpMax, boolean rewardsSuppressed) {
		this(challengeId, versionId, cohortId, studentId, number, AttemptKind.NORMAL, lifeAtStake, openedAt, expiresAt,
				rewardCoins, rewardXpMax, rewardsSuppressed);
	}

	/**
	 * @param kind lo que dijeron las condiciones de apertura; uno de recuperación no pone vida, no paga ni da XP
	 * @param rewardsSuppressed el alumno ya había aprobado: no paga ni pone vida
	 */
	public Attempt(UUID challengeId, UUID versionId, UUID cohortId, UUID studentId, int number, AttemptKind kind,
			boolean lifeAtStake, Instant openedAt, Instant expiresAt, int rewardCoins, int rewardXpMax,
			boolean rewardsSuppressed) {
		if (number < 1) {
			throw new IllegalArgumentException("Los intentos se numeran desde 1: " + number);
		}
		if (lifeAtStake && rewardsSuppressed) {
			throw new IllegalArgumentException("Quien ya aprobó no pone una vida en juego");
		}
		if (kind == AttemptKind.RECOVERY && (lifeAtStake || rewardCoins != 0 || rewardXpMax != 0)) {
			throw new IllegalArgumentException("Un intento de recuperación no pone vida, no paga ni da XP");
		}
		this.kind = Objects.requireNonNull(kind);
		this.challengeId = Objects.requireNonNull(challengeId);
		this.versionId = Objects.requireNonNull(versionId);
		this.cohortId = Objects.requireNonNull(cohortId);
		this.studentId = Objects.requireNonNull(studentId);
		this.number = number;
		this.status = AttemptStatus.OPEN;
		this.lifeAtStake = lifeAtStake;
		this.openedAt = Objects.requireNonNull(openedAt);
		this.expiresAt = expiresAt;
		this.rewardCoins = rewardCoins;
		this.rewardXpMax = rewardXpMax;
		this.rewardsSuppressed = rewardsSuppressed;
	}

	/**
	 * Lo que vale al cerrarlo, que puede no ser lo que valía al abrirlo: si otro intento normal ya tiene aprobado el
	 * desafío, este no paga. Se llama antes de {@link #grade}, con el resultado bloqueado.
	 */
	public void decideRewards(boolean passedElsewhere) {
		requireOpen();
		if (kind == AttemptKind.RECOVERY && passedElsewhere) {
			throw new IllegalArgumentException("Uno de recuperación no depende de los demás: no paga nunca");
		}
		this.rewardsSuppressed = passedElsewhere;
	}

	/**
	 * Lo cierra corregido, una sola vez.
	 *
	 * @param score de 0 a 100 con hasta dos decimales
	 */
	public void grade(BigDecimal score, boolean passed, int coins, int xp, boolean lifeLost, ClosedBy by, Instant now) {
		grade(score, passed, coins, xp, lifeLost, false, by, now);
	}

	/**
	 * Lo cierra corregido, una sola vez.
	 *
	 * @param score de 0 a 100 con hasta dos decimales
	 * @param lifeRecovered si devolvió una vida: solo uno de recuperación aprobado
	 */
	public void grade(BigDecimal score, boolean passed, int coins, int xp, boolean lifeLost, boolean lifeRecovered,
			ClosedBy by, Instant now) {
		requireOpen();
		requireRequestedBy(by);
		if (lifeRecovered && (kind != AttemptKind.RECOVERY || !passed)) {
			throw new IllegalArgumentException("Solo devuelve una vida un intento de recuperación aprobado");
		}
		if (kind == AttemptKind.RECOVERY && (coins != 0 || xp != 0)) {
			throw new IllegalArgumentException("Un intento de recuperación no paga monedas ni da XP");
		}
		Objects.requireNonNull(score);
		if (score.signum() < 0 || score.compareTo(BigDecimal.valueOf(100)) > 0 || score.stripTrailingZeros().scale() > 2) {
			throw new IllegalArgumentException("Una nota va de 0 a 100 con dos decimales: " + score);
		}
		if (!passed && (coins > 0 || xp > 0)) {
			throw new IllegalArgumentException("Un intento desaprobado no paga");
		}
		if (lifeLost && (passed || !lifeAtStake)) {
			throw new IllegalArgumentException("Solo pierde una vida un desaprobado que la tenía en juego");
		}
		this.status = AttemptStatus.GRADED;
		this.score = score.setScale(2, RoundingMode.UNNECESSARY);
		this.passed = passed;
		this.coinsAwarded = coins;
		this.xpAwarded = xp;
		this.lifeLost = lifeLost;
		this.lifeRecovered = lifeRecovered;
		this.closedBy = Objects.requireNonNull(by);
		this.closedAt = Objects.requireNonNull(now);
		clearGradingRequest();
	}

	/**
	 * La nota que pone el docente a un intento ya corregido. Lo que eso movió en la cuenta se anota con
	 * {@link #adjusted}.
	 *
	 * @param xp la que da hoy; 0 si desaprueba
	 * @param passedElsewhere si otro intento normal tiene aprobado el desafío
	 */
	public void correct(BigDecimal score, boolean passed, int xp, boolean passedElsewhere) {
		if (status != AttemptStatus.GRADED || isAnnulled()) {
			throw new IllegalStateException("Solo se corrige un intento corregido y sin anular, no uno " + status);
		}
		if (xp < 0 || !passed && xp > 0 || kind == AttemptKind.RECOVERY && (xp != 0 || passedElsewhere)) {
			throw new IllegalArgumentException("Esa experiencia no le corresponde a este intento: " + xp);
		}
		this.score = score.setScale(2, RoundingMode.UNNECESSARY);
		this.passed = passed;
		this.xpAwarded = xp;
		this.rewardsSuppressed = passedElsewhere;
		this.revision++;
	}

	/**
	 * Lo anula: deja de contar para la nota, el resultado, los intentos usados y el premio de los demás, y ya no da
	 * experiencia. La nota y el veredicto quedan como estaban, a la vista. Es definitivo.
	 */
	public void annul(UUID by, Instant now) {
		if (status != AttemptStatus.GRADED || isAnnulled()) {
			throw new IllegalStateException("Solo se anula un intento corregido y sin anular, no uno " + status);
		}
		this.annulledAt = Objects.requireNonNull(now);
		this.annulledBy = Objects.requireNonNull(by);
		this.xpAwarded = 0;
		this.revision++;
	}

	/** Si cuenta: corregido y sin anular. Las consultas de {@code Attempts} que dicen "sin anular" usan lo mismo. */
	public boolean counts() {
		return status == AttemptStatus.GRADED && !isAnnulled();
	}

	/** Si la nota que se muestra la puso el docente: anular es una revisión que no la cambia. */
	public boolean gradedByTeacher() {
		return revision > (isAnnulled() ? 1 : 0);
	}

	public boolean isAnnulled() {
		return annulledAt != null;
	}

	public Instant annulledAt() {
		return annulledAt;
	}

	/**
	 * Lo que quedó después de acomodar la cuenta.
	 *
	 * @param kept las monedas que este intento sigue teniendo pagadas
	 * @param livesMoved las vidas que se movieron <b>en esta revisión</b>: -1, 0 o 1. {@code life_lost} y
	 *     {@code life_recovered} dicen cómo quedó después de todas
	 */
	public void adjusted(BigDecimal kept, int livesMoved) {
		this.coinsAwarded = kept.setScale(0, RoundingMode.DOWN).intValueExact();
		this.unrecoveredCoins = passed && !isAnnulled() ? BigDecimal.ZERO : kept;
		if (livesMoved == 0) {
			return;
		}
		if (kind == AttemptKind.RECOVERY) {
			this.lifeRecovered = livesMoved > 0;
		} else {
			this.lifeLost = livesMoved < 0;
		}
	}

	/** Lo cierra sin nota (el alumno ya no cursa), una sola vez. */
	public void cancel(ClosedBy by, Instant now) {
		requireOpen();
		requireRequestedBy(by);
		this.status = AttemptStatus.CANCELLED;
		this.closedBy = Objects.requireNonNull(by);
		this.closedAt = Objects.requireNonNull(now);
		clearGradingRequest();
	}

	/**
	 * Lo deja en corrección, una sola vez: sigue abierto hasta que el contenido tenga la nota.
	 *
	 * @param by quién lo iba a cerrar; con ese {@code closedBy} se cierra después
	 */
	public void requestGrading(ClosedBy by, Instant now) {
		requireOpen();
		if (gradingRequestedAt != null) {
			throw new IllegalStateException("El intento ya está en corrección");
		}
		this.gradingRequestedBy = Objects.requireNonNull(by);
		this.gradingRequestedAt = Objects.requireNonNull(now);
	}

	public boolean isOpen() {
		return status == AttemptStatus.OPEN;
	}

	/** Abierto y en corrección: se entregó o venció y el contenido todavía no tiene la nota. */
	public boolean isGradingPending() {
		return isOpen() && gradingRequestedAt != null;
	}

	/**
	 * Abierto, <b>sin corrección pedida</b> y con su hora ya pasada, aunque nadie lo haya cerrado todavía: lo que
	 * le toca cerrar al vencimiento. Uno en corrección nunca está vencido, tampoco después de su hora: ya se
	 * entregó (o ya lo tomó el vencimiento) y lo cierra la nota. Quien necesite saber si todavía se puede escribir
	 * en él mira además {@link #isGradingPending()}.
	 */
	public boolean isExpiredAt(Instant now) {
		return isOpen() && !isGradingPending() && AttemptExpiry.expired(expiresAt, now);
	}

	private void requireOpen() {
		if (!isOpen()) {
			throw new IllegalStateException("El intento ya se cerró (" + status + ")");
		}
	}

	/** Uno en corrección se cierra con el {@code closedBy} que quedó anotado al pedirla. */
	private void requireRequestedBy(ClosedBy by) {
		if (gradingRequestedBy != null && by != gradingRequestedBy) {
			throw new IllegalArgumentException("El intento en corrección lo cierra " + gradingRequestedBy + ", no " + by);
		}
	}

	private void clearGradingRequest() {
		this.gradingRequestedAt = null;
		this.gradingRequestedBy = null;
	}

	public UUID id() {
		return id;
	}

	public UUID challengeId() {
		return challengeId;
	}

	public UUID versionId() {
		return versionId;
	}

	public UUID cohortId() {
		return cohortId;
	}

	public UUID studentId() {
		return studentId;
	}

	public int number() {
		return number;
	}

	public AttemptStatus status() {
		return status;
	}

	public boolean lifeAtStake() {
		return lifeAtStake;
	}

	public Instant openedAt() {
		return openedAt;
	}

	public Instant expiresAt() {
		return expiresAt;
	}

	public Instant closedAt() {
		return closedAt;
	}

	public ClosedBy closedBy() {
		return closedBy;
	}

	public BigDecimal score() {
		return score;
	}

	public Boolean passed() {
		return passed;
	}

	public int rewardCoins() {
		return rewardCoins;
	}

	public int rewardXpMax() {
		return rewardXpMax;
	}

	public boolean rewardsSuppressed() {
		return rewardsSuppressed;
	}

	public int revision() {
		return revision;
	}

	public BigDecimal unrecoveredCoins() {
		return unrecoveredCoins;
	}

	public Integer coinsAwarded() {
		return coinsAwarded;
	}

	public Integer xpAwarded() {
		return xpAwarded;
	}

	public AttemptKind kind() {
		return kind;
	}

	public boolean isRecovery() {
		return kind == AttemptKind.RECOVERY;
	}

	public Boolean lifeRecovered() {
		return lifeRecovered;
	}

	public Boolean lifeLost() {
		return lifeLost;
	}

	/** Cuándo se pidió la corrección; {@code null} si no está en corrección. */
	public Instant gradingRequestedAt() {
		return gradingRequestedAt;
	}

	/** Quién lo iba a cerrar cuando se pidió la corrección; {@code null} si no está en corrección. */
	public ClosedBy gradingRequestedBy() {
		return gradingRequestedBy;
	}
}
