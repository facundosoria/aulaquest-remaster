package com.aulaquest.theoretical.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.theoretical.domain.Composition;
import com.aulaquest.theoretical.domain.CompositionEntry;
import com.aulaquest.theoretical.domain.CompositionPool;
import com.aulaquest.theoretical.domain.Question;
import com.aulaquest.theoretical.domain.QuestionVersion;
import com.aulaquest.theoretical.domain.TheoreticalAccess;
import com.aulaquest.theoretical.domain.port.CompositionEntries;
import com.aulaquest.theoretical.domain.port.CompositionPools;
import com.aulaquest.theoretical.domain.port.Compositions;
import com.aulaquest.theoretical.domain.port.QuestionVersions;
import com.aulaquest.theoretical.domain.port.Questions;
import com.aulaquest.theoretical.domain.port.TheoreticalLocks;
import com.aulaquest.theoretical.domain.rules.CompositionRules;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La composición de un desafío teórico: verla (con las claves) y armarla entera de una vez, con el desafío en
 * borrador. Componer bloquea la composición y la relee: si {@code challenges} la congeló al publicar mientras
 * tanto, 409. Dos primeras composiciones a la vez chocan contra el único del desafío: la que pierde vuelve a
 * empezar una vez, la encuentra y la reemplaza.
 */
@Service
public class CompositionService {

	private final ChallengeDirectory challenges;
	private final Compositions compositions;
	private final CompositionEntries entries;
	private final CompositionPools pools;
	private final Questions questions;
	private final QuestionVersions versions;
	private final TheoreticalLocks locks;
	private final TheoreticalGuard guard;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public CompositionService(ChallengeDirectory challenges, Compositions compositions, CompositionEntries entries,
			CompositionPools pools, Questions questions, QuestionVersions versions, TheoreticalLocks locks,
			TheoreticalGuard guard, PlatformTransactionManager transactions, Clock clock) {
		this.challenges = challenges;
		this.compositions = compositions;
		this.entries = entries;
		this.pools = pools;
		this.questions = questions;
		this.versions = versions;
		this.locks = locks;
		this.guard = guard;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public CompositionDetails get(AuthenticatedUser user, UUID challengeId) {
		ChallengeSummary challenge = theoretical(challengeId);
		guard.require(challenge.cohortId(), user, TheoreticalAccess::canReadComposition);
		Composition composition = compositions.findByChallengeId(challengeId)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "El desafío todavía no tiene composición."));
		return details(composition);
	}

	public CompositionDetails put(AuthenticatedUser user, UUID challengeId, CompositionInput input) {
		try {
			return transaction.execute(status -> compose(user, challengeId, input));
		} catch (DataIntegrityViolationException createdByAnother) {
			return transaction.execute(status -> compose(user, challengeId, input));
		}
	}

	private CompositionDetails compose(AuthenticatedUser user, UUID challengeId, CompositionInput input) {
		// Primero el bloqueo y después la lectura del desafío: una publicación que congeló la composición
		// mientras esperaba ya se ve (en la composición releída y en el estado del desafío).
		Optional<Composition> locked = locks.lockComposition(challengeId);
		ChallengeSummary challenge = theoretical(challengeId);
		guard.requireWritable(challenge.cohortId(), user, TheoreticalAccess::canCompose);
		locked.ifPresent(Composition::requireEditable);
		if (challenge.status() != ChallengeStatus.DRAFT) {
			throw new ProblemException(ProblemType.CONFLICT, "Solo se compone un desafío en borrador.");
		}
		List<CompositionInput.Entry> asked = input.entries() == null ? List.of() : input.entries();
		List<CompositionInput.Pool> askedPools = input.pools() == null ? List.of() : input.pools();
		CompositionRules.check(asked.stream().map(e -> new CompositionRules.Entry(e.questionId(), e.points(), e.pool()))
				.toList(), askedPools.stream().map(p -> new CompositionRules.Pool(p.key(), p.drawCount())).toList());
		List<QuestionVersion> chosen = new ArrayList<>();
		for (CompositionInput.Entry entry : asked) {
			chosen.add(currentVersionInCohort(entry.questionId(), challenge.cohortId()));
		}

		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		Composition composition;
		if (locked.isPresent()) {
			composition = locked.get();
			composition.replace(input.shuffleQuestions(), user.accountId(), now);
			entries.deleteByCompositionId(composition.id());
			pools.deleteByCompositionId(composition.id());
			entries.flush();
		} else {
			composition = compositions.saveAndFlush(new Composition(challengeId, challenge.cohortId(),
					input.shuffleQuestions(), user.accountId(), now));
		}
		Map<String, UUID> poolIds = new HashMap<>();
		for (CompositionInput.Pool pool : askedPools) {
			poolIds.put(pool.key(), pools.save(new CompositionPool(composition.id(), pool.key(), pool.drawCount())).id());
		}
		for (int i = 0; i < asked.size(); i++) {
			CompositionInput.Entry entry = asked.get(i);
			entries.save(new CompositionEntry(composition.id(), i + 1, chosen.get(i).id(), entry.points(),
					entry.pool() == null ? null : poolIds.get(entry.pool())));
		}
		entries.flush();
		return details(composition);
	}

	/** La versión vigente de una pregunta del banco de esa cohorte; si no, 400 (es lo que se pidió). */
	private QuestionVersion currentVersionInCohort(UUID questionId, UUID cohortId) {
		Question question = questions.findById(questionId)
				.filter(q -> !q.isDeleted() && q.cohortId().equals(cohortId))
				.orElseThrow(() -> new ProblemException(ProblemType.VALIDATION_ERROR,
						"La pregunta " + questionId + " no está en el banco de la cohorte del desafío."));
		return versions.findByQuestionIdAndNumber(question.id(), question.currentVersion()).orElseThrow();
	}

	private CompositionDetails details(Composition composition) {
		List<CompositionPool> savedPools = pools.findByCompositionId(composition.id());
		Map<UUID, String> poolKeys = new HashMap<>();
		savedPools.forEach(pool -> poolKeys.put(pool.id(), pool.key()));
		List<CompositionEntry> savedEntries = entries.findByCompositionIdOrderByPosition(composition.id());
		Map<UUID, QuestionVersion> byId = new HashMap<>();
		versions.findByIdIn(savedEntries.stream().map(CompositionEntry::questionVersionId).toList())
				.forEach(version -> byId.put(version.id(), version));
		List<CompositionDetails.Entry> shown = savedEntries.stream().map(entry -> {
			QuestionVersion version = byId.get(entry.questionVersionId());
			return new CompositionDetails.Entry(entry.position(), version.questionId(), version.number(), version.type(),
					version.statement(), entry.points(), entry.poolId() == null ? null : poolKeys.get(entry.poolId()),
					version.payload(), version.answerKey());
		}).toList();
		return new CompositionDetails(composition.challengeId(), composition.shuffleQuestions(), composition.isFrozen(),
				composition.frozenAt(), shown,
				savedPools.stream().map(pool -> new CompositionDetails.Pool(pool.key(), pool.drawCount())).toList(),
				composition.updatedAt());
	}

	/** Un desafío teórico de la organización; uno que no existe es 404 y uno de otro tipo, 409. */
	private ChallengeSummary theoretical(UUID challengeId) {
		ChallengeSummary challenge = challenges.find(challengeId)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe ese desafío."));
		if (challenge.kind() != ChallengeKind.THEORETICAL) {
			throw new ProblemException(ProblemType.CONFLICT, "El desafío no es teórico.");
		}
		return challenge;
	}
}
