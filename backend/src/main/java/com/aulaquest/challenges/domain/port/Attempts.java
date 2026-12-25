package com.aulaquest.challenges.domain.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.domain.Attempt;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.AttemptStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

/** Los intentos de la organización del hilo. Se cambian con el resultado y el intento bloqueados ({@link RowLocks}). */
public interface Attempts {

	/** Guarda ya: el intento necesita su id antes de preparar el contenido y poner la vida en juego. */
	Attempt saveAndFlush(Attempt attempt);

	Optional<Attempt> findById(UUID id);

	/** Para {@code AttemptDirectory.findAll}. */
	List<Attempt> findByIdIn(Collection<UUID> ids);

	/** Para la planilla: todos los de esos alumnos en esos desafíos, en una sola consulta. */
	List<Attempt> findByChallengeIdInAndStudentIdIn(Collection<UUID> challengeIds, Collection<UUID> studentIds);

	/** Para la planilla: de esos desafíos, los que alguien rindió (un intento normal, sin anular ni cancelar). */
	@Query("select distinct a.challengeId from ChallengeAttempt a where a.challengeId in :challengeIds"
			+ " and a.kind = com.aulaquest.challenges.spi.AttemptKind.NORMAL and a.annulledAt is null"
			+ " and a.status <> com.aulaquest.challenges.spi.AttemptStatus.CANCELLED")
	List<UUID> findTakenChallengeIds(Collection<UUID> challengeIds);

	/** Como {@link #findTakenChallengeIds}, solo los que rindió ese alumno. */
	@Query("select distinct a.challengeId from ChallengeAttempt a where a.challengeId in :challengeIds"
			+ " and a.studentId = :studentId and a.kind = com.aulaquest.challenges.spi.AttemptKind.NORMAL"
			+ " and a.annulledAt is null and a.status <> com.aulaquest.challenges.spi.AttemptStatus.CANCELLED")
	List<UUID> findChallengeIdsTakenBy(Collection<UUID> challengeIds, UUID studentId);

	/** Los del alumno en el desafío, el más nuevo primero. */
	List<Attempt> findByChallengeIdAndStudentIdOrderByNumberDesc(UUID challengeId, UUID studentId);

	/** Con {@code GRADED}, los que cuentan para el resultado. */
	List<Attempt> findByChallengeIdAndStudentIdAndStatusAndAnnulledAtIsNull(UUID challengeId, UUID studentId,
			AttemptStatus status);

	/** Los usados, de cualquier tipo: un anulado no cuenta. */
	int countByChallengeIdAndStudentIdAndAnnulledAtIsNull(UUID challengeId, UUID studentId);

	Optional<Attempt> findFirstByChallengeIdAndStudentIdAndStatus(UUID challengeId, UUID studentId, AttemptStatus status);

	/** El número más alto que usó el alumno en el desafío; 0 si no tiene. */
	@Query("select coalesce(max(a.number), 0) from ChallengeAttempt a where a.challengeId = :challengeId"
			+ " and a.studentId = :studentId")
	int maxNumber(UUID challengeId, UUID studentId);

	boolean existsByChallengeIdAndStatus(UUID challengeId, AttemptStatus status);

	/** Los de ese tipo del alumno en el desafío, sin los anulados: los de recuperación no cuentan para los gratis. */
	int countByChallengeIdAndStudentIdAndKindAndAnnulledAtIsNull(UUID challengeId, UUID studentId, AttemptKind kind);

	/** Si aprobó un intento de ese tipo: aprobar uno de recuperación no cuenta como "ya aprobó". */
	boolean existsByChallengeIdAndStudentIdAndKindAndPassedTrueAndAnnulledAtIsNull(UUID challengeId, UUID studentId,
			AttemptKind kind);

	/** Si uno de ese tipo se cerró en ese instante: de ahí sale de qué tipo fue el primer aprobado. */
	boolean existsByChallengeIdAndStudentIdAndKindAndClosedAt(UUID challengeId, UUID studentId, AttemptKind kind,
			Instant closedAt);

	/**
	 * Lo no recuperado de los intentos del alumno en el desafío, sin contar {@code exceptId}; 0 si no hay. Se lee con
	 * el resultado bloqueado.
	 */
	@Query("select coalesce(sum(a.unrecoveredCoins), 0) from ChallengeAttempt a where a.challengeId = :challengeId"
			+ " and a.studentId = :studentId and a.id <> :exceptId")
	BigDecimal unrecoveredCoins(UUID challengeId, UUID studentId, UUID exceptId);

	/** Si aprobó otro intento de ese tipo, sin contar {@code exceptId}: para corregir ese. */
	boolean existsByChallengeIdAndStudentIdAndKindAndPassedTrueAndAnnulledAtIsNullAndIdNot(UUID challengeId,
			UUID studentId, AttemptKind kind, UUID exceptId);

	long countByCohortIdAndStatus(UUID cohortId, AttemptStatus status);

	/** Para {@code ChallengeResults.gradedAttempts}. */
	int countByCohortIdAndStudentIdAndStatusAndAnnulledAtIsNull(UUID cohortId, UUID studentId, AttemptStatus status);

	/**
	 * La XP que le dieron al alumno sus intentos en cada desafío de la cohorte; un desafío sin intentos no aparece.
	 * Para {@code ChallengeResults.ofStudent}.
	 */
	@Query("select a.challengeId as challengeId, coalesce(sum(a.xpAwarded), 0) as xp from ChallengeAttempt a"
			+ " where a.cohortId = :cohortId and a.studentId = :studentId group by a.challengeId")
	List<XpByChallenge> xpByChallenge(UUID cohortId, UUID studentId);

	/** Una fila de {@link #xpByChallenge}. */
	interface XpByChallenge {

		UUID getChallengeId();

		long getXp();
	}

	/**
	 * Los de ese estado con la hora pasada y sin corrección pedida, el que venció antes primero. La tarea pide los
	 * abiertos: uno en corrección no es suyo, y si entrara en la página le sacaría el lugar a uno que sí.
	 */
	@Query("select a.id from ChallengeAttempt a where a.status = :status and a.expiresAt <= :now"
			+ " and a.gradingRequestedAt is null order by a.expiresAt, a.id")
	List<UUID> findExpiredIds(AttemptStatus status, Instant now, Pageable pageable);
}
