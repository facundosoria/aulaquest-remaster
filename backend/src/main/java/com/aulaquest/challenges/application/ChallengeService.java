package com.aulaquest.challenges.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.domain.Challenge;
import com.aulaquest.challenges.domain.ChallengeVersion;
import com.aulaquest.challenges.domain.ChallengesAccess;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.ChallengeVersions;
import com.aulaquest.challenges.domain.port.Challenges;
import com.aulaquest.challenges.domain.port.RowLocks;
import com.aulaquest.challenges.domain.rules.AttemptBudget;
import com.aulaquest.challenges.domain.rules.ChallengeSettings;
import com.aulaquest.challenges.domain.rules.Difficulty;
import com.aulaquest.challenges.spi.AttemptKind;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.ChallengeContent;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.event.ChallengeArchived;
import com.aulaquest.challenges.spi.event.ChallengePublished;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * La autoría de los desafíos: listar, crear, ver, editar (solo en borrador), publicar y archivar.
 * Editar, publicar y archivar bloquean la fila del desafío; abrir un intento la bloquea para compartir,
 * así un archivo no se cruza con una apertura.
 */
@Service
public class ChallengeService {

	private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

	private final Challenges challenges;
	private final ChallengeVersions versions;
	private final Attempts attempts;
	private final RowLocks locks;
	private final ChallengesGuard guard;
	private final CohortMemberships memberships;
	private final ChallengeContents contents;
	private final RewardParameters parameters;
	private final ApplicationEventPublisher events;
	private final Clock clock;

	public ChallengeService(Challenges challenges, ChallengeVersions versions, Attempts attempts, RowLocks locks,
			ChallengesGuard guard, CohortMemberships memberships, ChallengeContents contents, RewardParameters parameters,
			ApplicationEventPublisher events, Clock clock) {
		this.challenges = challenges;
		this.versions = versions;
		this.attempts = attempts;
		this.locks = locks;
		this.guard = guard;
		this.memberships = memberships;
		this.contents = contents;
		this.parameters = parameters;
		this.events = events;
		this.clock = clock;
	}

	/** El personal ve todos (o los de un estado); el alumno que cursa, solo los publicados. */
	@Transactional(readOnly = true)
	public Page<ChallengeDetails> list(AuthenticatedUser user, UUID cohortId, ChallengeStatus status, int page, int size) {
		ChallengesAccess access = guard.of(cohortId, user).access();
		Pageable pageable = Pages.request(page, size, NEWEST_FIRST);
		if (access.canSeeAll()) {
			Page<Challenge> found = status == null ? challenges.findByCohortId(cohortId, pageable)
					: challenges.findByCohortIdAndStatus(cohortId, status, pageable);
			return found.map(this::forStaff);
		}
		if (access.canAttempt()) {
			return challenges.findByCohortIdAndStatus(cohortId, ChallengeStatus.PUBLISHED, pageable)
					.map(challenge -> forStudent(challenge, user));
		}
		throw ChallengesGuard.forbidden();
	}

	@Transactional
	public ChallengeDetails create(AuthenticatedUser user, UUID cohortId, ChallengeInput input) {
		guard.require(cohortId, user, ChallengesAccess::canWrite);
		requireOpen(cohortId);
		if (input.kind() == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta el tipo del desafío.");
		}
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		String title = ChallengeSettings.title(input.title());
		String description = ChallengeSettings.description(input.description());
		ChallengeSettings settings = merged(ChallengeSettings.defaults(required(input.difficulty())), input, now)
				.withinRetryCeiling(parameters.maxRetries());
		Challenge challenge = challenges.save(new Challenge(cohortId, input.kind(), title, description, settings,
				user.accountId(), now));
		return forStaff(challenge);
	}

	@Transactional(readOnly = true)
	public ChallengeDetails get(AuthenticatedUser user, UUID challengeId) {
		Challenge challenge = find(challengeId);
		ChallengesAccess access = guard.of(challenge.cohortId(), user).access();
		if (access.canSeeAll()) {
			return forStaff(challenge);
		}
		if (access.canAttempt()) {
			if (challenge.status() != ChallengeStatus.PUBLISHED) {
				throw notFound();
			}
			return forStudent(challenge, user);
		}
		throw ChallengesGuard.forbidden();
	}

	/** Un campo en {@code null} queda como estaba; el tipo no cambia. Solo en borrador. */
	@Transactional
	public ChallengeDetails edit(AuthenticatedUser user, UUID challengeId, ChallengeInput input) {
		Challenge challenge = writable(user, challengeId);
		if (input.kind() != null && input.kind() != challenge.kind()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El tipo de un desafío no cambia.");
		}
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		String title = input.title() == null ? challenge.title() : ChallengeSettings.title(input.title());
		String description = input.description() == null ? challenge.description()
				: ChallengeSettings.description(input.description());
		ChallengeSettings settings = merged(challenge.settings(), input, now);
		if (input.retries() != null) {
			settings.withinRetryCeiling(parameters.maxRetries());
		}
		challenge.edit(title, description, settings, now);
		return forStaff(challenge);
	}

	/**
	 * Pide el contenido listo; congela la configuración en la versión 1 y le
	 * pide al contenido que congele la suya, en la misma transacción.
	 */
	@Transactional
	public ChallengeDetails publish(AuthenticatedUser user, UUID challengeId) {
		Challenge challenge = writable(user, challengeId);
		if (challenge.status() != ChallengeStatus.DRAFT) {
			throw new ProblemException(ProblemType.CONFLICT, "Solo se publica un desafío en borrador.");
		}
		ChallengeContent content = contents.forKind(challenge.kind()).orElseThrow(() -> notReady("NO_CONTENT_MODULE"));
		content.notReadyReason(challenge.id()).ifPresent(reason -> {
			throw notReady(reason);
		});
		// Congelar espera la fila del contenido (un cambio de la composición sin confirmar): la hora de la
		// publicación se toma después.
		content.freeze(challenge.id());
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		challenge.publish(now);
		ChallengeVersion version = versions.save(new ChallengeVersion(challenge.id(), 1, challenge.settings(), now));
		events.publishEvent(new ChallengePublished(organization(), challenge.cohortId(), challenge.id(), challenge.kind(),
				challenge.settings().mandatory(), now));
		return ChallengeDetails.forStaff(challenge, version.number());
	}

	/** Con un intento abierto, 409: un intento de un desafío archivado no se podría entregar. */
	@Transactional
	public ChallengeDetails archive(AuthenticatedUser user, UUID challengeId) {
		Challenge challenge = writable(user, challengeId);
		if (attempts.existsByChallengeIdAndStatus(challengeId, AttemptStatus.OPEN)) {
			throw new ProblemException(ProblemType.CONFLICT, "El desafío tiene intentos abiertos.",
					Map.of("reason", "OPEN_ATTEMPTS"));
		}
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		challenge.archive(now);
		events.publishEvent(new ChallengeArchived(organization(), challenge.cohortId(), challenge.id(), now));
		return forStaff(challenge);
	}

	/** El desafío bloqueado, si quien pide puede escribirlo y la cohorte no está archivada. */
	private Challenge writable(AuthenticatedUser user, UUID challengeId) {
		Challenge challenge = locks.lockChallenge(challengeId).orElseThrow(ChallengeService::notFound);
		guard.require(challenge.cohortId(), user, ChallengesAccess::canWrite);
		requireOpen(challenge.cohortId());
		return challenge;
	}

	/**
	 * 409 si la cohorte está archivada. La deja tomada para compartir hasta el final: un archivo en curso termina antes
	 * de que esto responda, y uno que empieza después espera a que se confirme lo que se escribe.
	 */
	private void requireOpen(UUID cohortId) {
		if (!memberships.confirmOpen(cohortId)) {
			throw new ProblemException(ProblemType.CONFLICT, "La cohorte está archivada.");
		}
	}

	private Challenge find(UUID challengeId) {
		return challenges.findById(challengeId).orElseThrow(ChallengeService::notFound);
	}

	private ChallengeDetails forStaff(Challenge challenge) {
		return ChallengeDetails.forStaff(challenge, versionNumber(challenge));
	}

	private ChallengeDetails forStudent(Challenge challenge, AuthenticatedUser user) {
		int opened = attempts.countByChallengeIdAndStudentIdAndKindAndAnnulledAtIsNull(challenge.id(), user.accountId(),
				AttemptKind.NORMAL);
		return ChallengeDetails.forStudent(challenge, versionNumber(challenge),
				AttemptBudget.freeAttemptsLeft(opened, challenge.settings().retries()));
	}

	private Integer versionNumber(Challenge challenge) {
		if (challenge.publishedAt() == null) {
			return null;
		}
		return versions.findFirstByChallengeIdOrderByNumberDesc(challenge.id()).map(ChallengeVersion::number).orElse(null);
	}

	/** Lo que viene en el pedido sobre lo que había; el vencimiento nuevo tiene que estar en el futuro. */
	private static ChallengeSettings merged(ChallengeSettings base, ChallengeInput input, Instant now) {
		return new ChallengeSettings(
				input.difficulty() == null ? base.difficulty() : input.difficulty(),
				input.mandatory() == null ? base.mandatory() : input.mandatory(),
				input.retries() == null ? base.retries() : input.retries(),
				input.approvalThreshold() == null ? base.approvalThreshold() : input.approvalThreshold(),
				input.timeLimitMinutes() == null ? base.timeLimitMinutes() : input.timeLimitMinutes(),
				input.dueAt() == null ? base.dueAt() : ChallengeSettings.futureDueAt(input.dueAt(), now),
				input.coins() == null ? base.coins() : input.coins(),
				input.xp() == null ? base.xp() : input.xp(),
				input.countedAttempt() == null ? base.countedAttempt() : input.countedAttempt(),
				input.correctionRelease() == null ? base.correctionRelease() : input.correctionRelease());
	}

	private static Difficulty required(Difficulty difficulty) {
		if (difficulty == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta la dificultad.");
		}
		return difficulty;
	}

	private static ProblemException notReady(String reason) {
		return new ProblemException(ProblemType.CONTENT_NOT_READY, "El contenido del desafío no está listo: " + reason + ".",
				Map.of("reason", reason));
	}

	static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe ese desafío.");
	}

	private static UUID organization() {
		return TenantScope.current().orElseThrow(() -> new IllegalStateException("Sin organización en el hilo"));
	}
}
