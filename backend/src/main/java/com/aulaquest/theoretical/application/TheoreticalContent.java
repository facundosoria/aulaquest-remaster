package com.aulaquest.theoretical.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptView;
import com.aulaquest.challenges.spi.ChallengeContent;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.challenges.spi.GradingStart;
import com.aulaquest.challenges.spi.OpenAttempt;
import com.aulaquest.theoretical.domain.Answer;
import com.aulaquest.theoretical.domain.AttemptQuestion;
import com.aulaquest.theoretical.domain.Composition;
import com.aulaquest.theoretical.domain.CompositionEntry;
import com.aulaquest.theoretical.domain.CompositionPool;
import com.aulaquest.theoretical.domain.ManualGrading;
import com.aulaquest.theoretical.domain.QuestionVersion;
import com.aulaquest.theoretical.domain.grading.Correctors;
import com.aulaquest.theoretical.domain.grading.Grade;
import com.aulaquest.theoretical.domain.port.Answers;
import com.aulaquest.theoretical.domain.port.AttemptQuestions;
import com.aulaquest.theoretical.domain.port.CompositionEntries;
import com.aulaquest.theoretical.domain.port.CompositionPools;
import com.aulaquest.theoretical.domain.port.Compositions;
import com.aulaquest.theoretical.domain.port.ManualGradings;
import com.aulaquest.theoretical.domain.port.QuestionVersions;
import com.aulaquest.theoretical.domain.port.TheoreticalLocks;
import com.aulaquest.theoretical.domain.rules.Draw;
import com.aulaquest.theoretical.domain.rules.QuestionShapes;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * El enchufe de {@code theoretical} en {@code challenges} ({@code challenges.spi.ChallengeContent}). Corre
 * dentro de la transacción de {@code challenges} ({@code MANDATORY}): no abre otra ni publica eventos.
 *
 * <ul>
 *   <li>{@code notReadyReason}: {@code NO_COMPOSITION} si el desafío no tiene composición, y
 *       {@code OPEN_ANSWER_NOT_AVAILABLE} si tiene una pregunta abierta (todavía nadie la puede corregir). Bloquea
 *       la composición: un {@code compose} sin confirmar no se cuela entre esta revisión y el congelado.</li>
 *   <li>{@code freeze}: congela la composición, con la fila bloqueada (componer la bloquea igual).</li>
 *   <li>{@code prepare}: sortea los grupos, ordena (mezcla si corresponde) y guarda las preguntas del intento
 *       con su versión, sus puntos y el orden mostrado de emparejar y ordenar.</li>
 *   <li>{@code startGrading}: {@code PENDING} si hay una abierta respondida que el docente todavía no corrigió; la
 *       primera vez anota la corrección pendiente ({@link ManualGrading}). Si no, {@code READY}.</li>
 *   <li>{@code grade}: corrige cada pregunta con la versión que vio el alumno, guarda lo obtenido y devuelve la
 *       nota; de una abierta respondida toma lo que puso el docente. {@code challenges} lo llama con el intento
 *       bloqueado: ninguna respuesta entra en el medio.</li>
 * </ul>
 */
@Service
public class TheoreticalContent implements ChallengeContent {

	static final String NO_COMPOSITION = "NO_COMPOSITION";
	static final String OPEN_ANSWER_NOT_AVAILABLE = "OPEN_ANSWER_NOT_AVAILABLE";

	private final Compositions compositions;
	private final CompositionEntries entries;
	private final CompositionPools pools;
	private final QuestionVersions versions;
	private final AttemptQuestions attemptQuestions;
	private final Answers answers;
	private final TheoreticalLocks locks;
	private final ManualGradings gradings;
	private final AttemptDirectory attempts;
	private final RandomGenerator random;
	private final Clock clock;

	public TheoreticalContent(Compositions compositions, CompositionEntries entries, CompositionPools pools,
			QuestionVersions versions, AttemptQuestions attemptQuestions, Answers answers, TheoreticalLocks locks,
			ManualGradings gradings, AttemptDirectory attempts,
			@Qualifier("theoreticalRandom") RandomGenerator random, Clock clock) {
		this.compositions = compositions;
		this.entries = entries;
		this.pools = pools;
		this.versions = versions;
		this.attemptQuestions = attemptQuestions;
		this.answers = answers;
		this.locks = locks;
		this.gradings = gradings;
		this.attempts = attempts;
		this.random = random;
		this.clock = clock;
	}

	@Override
	public ChallengeKind kind() {
		return ChallengeKind.THEORETICAL;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<String> notReadyReason(UUID challengeId) {
		Optional<Composition> composition = locks.lockComposition(challengeId);
		if (composition.isEmpty()) {
			return Optional.of(NO_COMPOSITION);
		}
		List<UUID> asked = entries.findByCompositionIdOrderByPosition(composition.get().id()).stream()
				.map(CompositionEntry::questionVersionId).toList();
		boolean open = versions.findByIdIn(asked).stream().anyMatch(v -> v.type() == QuestionType.OPEN_ANSWER);
		return open ? Optional.of(OPEN_ANSWER_NOT_AVAILABLE) : Optional.empty();
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void freeze(UUID challengeId) {
		Composition composition = locks.lockComposition(challengeId)
				.orElseThrow(() -> new IllegalStateException("Se congela un desafío sin composición: " + challengeId));
		composition.freeze(clock.instant().truncatedTo(ChronoUnit.MICROS));
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void prepare(OpenAttempt attempt) {
		Composition composition = compositions.findByChallengeId(attempt.challengeId())
				.filter(Composition::isFrozen)
				.orElseThrow(() -> new IllegalStateException("Un intento de un desafío sin composición congelada"));
		List<CompositionEntry> composed = entries.findByCompositionIdOrderByPosition(composition.id());
		Map<UUID, String> poolKeys = new HashMap<>();
		Map<String, Integer> drawCounts = new HashMap<>();
		for (CompositionPool pool : pools.findByCompositionId(composition.id())) {
			poolKeys.put(pool.id(), pool.key());
			drawCounts.put(pool.key(), pool.drawCount());
		}
		Map<Integer, CompositionEntry> byPosition = new HashMap<>();
		List<Draw.Candidate> candidates = new ArrayList<>();
		for (CompositionEntry entry : composed) {
			byPosition.put(entry.position(), entry);
			candidates.add(new Draw.Candidate(entry.position(), entry.poolId() == null ? null : poolKeys.get(entry.poolId())));
		}
		Map<UUID, QuestionVersion> byId = new HashMap<>();
		versions.findByIdIn(composed.stream().map(CompositionEntry::questionVersionId).toList())
				.forEach(version -> byId.put(version.id(), version));

		List<Integer> drawn = Draw.questions(candidates, drawCounts, composition.shuffleQuestions(), random);
		for (int i = 0; i < drawn.size(); i++) {
			CompositionEntry entry = byPosition.get(drawn.get(i));
			QuestionVersion version = byId.get(entry.questionVersionId());
			attemptQuestions.save(new AttemptQuestion(attempt.attemptId(), i + 1, version.id(), entry.points(),
					displayOrder(version)));
		}
	}

	/**
	 * No bloquea la fila de la corrección: {@code challenges} ya tiene el intento bloqueado, así que dos entregas no
	 * la crean a la vez, y el docente la confirma junto con los puntos antes de avisar. Va en la transacción de
	 * {@code challenges}: si se deshace, no queda nada.
	 */
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public GradingStart startGrading(UUID attemptId, ClosedBy by) {
		Optional<ManualGrading> found = gradings.findByAttemptId(attemptId);
		if (found.isPresent()) {
			if (!found.get().isGraded()) {
				return GradingStart.PENDING;
			}
			found.get().done(clock.instant().truncatedTo(ChronoUnit.MICROS));
			return GradingStart.READY;
		}
		int open = openAnswered(attemptId);
		if (open == 0) {
			return GradingStart.READY;
		}
		AttemptView attempt = attempts.find(attemptId).orElseThrow();
		gradings.save(new ManualGrading(attemptId, attempt.cohortId(), attempt.challengeId(), attempt.studentId(), open,
				clock.instant().truncatedTo(ChronoUnit.MICROS)));
		return GradingStart.PENDING;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public BigDecimal grade(UUID attemptId) {
		List<AttemptQuestion> asked = attemptQuestions.findByAttemptIdOrderByPosition(attemptId);
		Map<UUID, QuestionVersion> byId = new HashMap<>();
		versions.findByIdIn(asked.stream().map(AttemptQuestion::questionVersionId).toList())
				.forEach(version -> byId.put(version.id(), version));
		Map<Integer, Answer> given = new HashMap<>();
		answers.findByAttemptId(attemptId).forEach(answer -> given.put(answer.position(), answer));

		List<BigDecimal> earned = new ArrayList<>();
		List<BigDecimal> possible = new ArrayList<>();
		for (AttemptQuestion question : asked) {
			QuestionVersion version = byId.get(question.questionVersionId());
			Answer answer = given.get(question.position());
			BigDecimal points;
			if (version.type() == QuestionType.OPEN_ANSWER && answer != null && answer.hasText()) {
				points = question.earned();
				if (points == null) {
					throw new IllegalStateException("Se corrige el intento " + attemptId + " sin los puntos del docente en la "
							+ question.position());
				}
			} else {
				BigDecimal fraction = Correctors.of(version.type()).score(version.answerKey(),
						answer == null ? null : answer.answer());
				points = Grade.earned(question.points(), fraction);
				question.grade(points);
			}
			earned.add(points);
			possible.add(question.points());
		}
		return Grade.of(earned, possible);
	}

	/** Cuántas abiertas del intento tienen texto. */
	private int openAnswered(UUID attemptId) {
		List<AttemptQuestion> asked = attemptQuestions.findByAttemptIdOrderByPosition(attemptId);
		Set<UUID> open = versions.findByIdIn(asked.stream().map(AttemptQuestion::questionVersionId).toList()).stream()
				.filter(v -> v.type() == QuestionType.OPEN_ANSWER).map(QuestionVersion::id).collect(Collectors.toSet());
		Set<Integer> written = answers.findByAttemptId(attemptId).stream().filter(Answer::hasText).map(Answer::position)
				.collect(Collectors.toSet());
		return (int) asked.stream()
				.filter(q -> open.contains(q.questionVersionId()) && written.contains(q.position())).count();
	}

	/** El orden que va a ver el alumno: la derecha mezclada en emparejar; en ordenar, nunca el correcto. */
	private List<String> displayOrder(QuestionVersion version) {
		return switch (version.type()) {
			case MATCHING -> Draw.shuffled(QuestionShapes.orderedIds(version.payload().path("right")), random);
			case ORDERING -> Draw.neverCorrect(version.answerKey().path("order").valueStream()
					.map(id -> id.stringValue("")).toList(), random);
			default -> null;
		};
	}
}
