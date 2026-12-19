package com.aulaquest.theoretical.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.theoretical.domain.Question;
import com.aulaquest.theoretical.domain.QuestionVersion;
import com.aulaquest.theoretical.domain.TheoreticalAccess;
import com.aulaquest.theoretical.domain.port.QuestionVersions;
import com.aulaquest.theoretical.domain.port.Questions;
import com.aulaquest.theoretical.domain.port.TheoreticalLocks;
import com.aulaquest.theoretical.domain.rules.QuestionShapes;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El banco de una cohorte: listar, cargar, ver, editar (versión nueva) y borrar. Todo lo que entra pasa por
 * {@link QuestionShapes}; en una cohorte archivada, el banco no se toca (409).
 */
@Service
public class QuestionService {

	private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

	private final Questions questions;
	private final QuestionVersions versions;
	private final TheoreticalLocks locks;
	private final TheoreticalGuard guard;
	private final Clock clock;

	public QuestionService(Questions questions, QuestionVersions versions, TheoreticalLocks locks, TheoreticalGuard guard,
			Clock clock) {
		this.questions = questions;
		this.versions = versions;
		this.locks = locks;
		this.guard = guard;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Page<QuestionDetails> list(AuthenticatedUser user, UUID cohortId, QuestionType type, int page, int size) {
		guard.require(cohortId, user, TheoreticalAccess::canReadBank);
		Pageable pageable = Pages.request(page, size, NEWEST_FIRST);
		Page<Question> found = type == null ? questions.findByCohortIdAndDeletedAtIsNull(cohortId, pageable)
				: questions.findByCohortIdAndTypeAndDeletedAtIsNull(cohortId, type, pageable);
		return found.map(this::current);
	}

	@Transactional
	public QuestionDetails create(AuthenticatedUser user, UUID cohortId, QuestionInput input) {
		guard.requireWritable(cohortId, user, TheoreticalAccess::canWriteBank);
		QuestionShapes.Shaped shaped = QuestionShapes.question(input.type(), input.statement(), input.payload(),
				input.answerKey());
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		Question question = questions.saveAndFlush(new Question(cohortId, user.accountId(), input.type(), now));
		QuestionVersion version = versions.save(question.firstVersion(shaped, user.accountId(), now));
		return QuestionDetails.of(question, version);
	}

	@Transactional(readOnly = true)
	public QuestionDetails get(AuthenticatedUser user, UUID questionId) {
		Question question = visible(questions.findById(questionId).orElse(null));
		guard.require(question.cohortId(), user, TheoreticalAccess::canReadBank);
		return current(question);
	}

	/** Una versión nueva con el número siguiente; la anterior no cambia. El tipo no cambia. */
	@Transactional
	public QuestionDetails update(AuthenticatedUser user, UUID questionId, QuestionInput input) {
		Question question = visible(locks.lockQuestion(questionId).orElse(null));
		guard.requireWritable(question.cohortId(), user, TheoreticalAccess::canWriteBank);
		if (input.type() != question.type()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El tipo de una pregunta no cambia.");
		}
		QuestionShapes.Shaped shaped = QuestionShapes.question(input.type(), input.statement(), input.payload(),
				input.answerKey());
		QuestionVersion version = versions.save(question.nextVersion(shaped, user.accountId(), clock.instant().truncatedTo(ChronoUnit.MICROS)));
		return QuestionDetails.of(question, version);
	}

	/** Deja de verse en el banco; lo que ya la usa sigue con su versión. */
	@Transactional
	public void delete(AuthenticatedUser user, UUID questionId) {
		Question question = visible(locks.lockQuestion(questionId).orElse(null));
		guard.requireWritable(question.cohortId(), user, TheoreticalAccess::canWriteBank);
		question.delete(clock.instant().truncatedTo(ChronoUnit.MICROS));
	}

	private QuestionDetails current(Question question) {
		return QuestionDetails.of(question,
				versions.findByQuestionIdAndNumber(question.id(), question.currentVersion()).orElseThrow());
	}

	private static Question visible(Question question) {
		if (question == null || question.isDeleted()) {
			throw notFound();
		}
		return question;
	}

	static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe esa pregunta.");
	}
}
