package com.aulaquest.theoretical.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.challenges.spi.AttemptStatus;
import com.aulaquest.challenges.spi.AttemptView;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.theoretical.domain.Answer;
import com.aulaquest.theoretical.domain.AttemptQuestion;
import com.aulaquest.theoretical.domain.QuestionVersion;
import com.aulaquest.theoretical.domain.TheoreticalAccess;
import com.aulaquest.theoretical.domain.TheoreticalPermissions;
import com.aulaquest.theoretical.domain.port.Answers;
import com.aulaquest.theoretical.domain.port.AttemptQuestions;
import com.aulaquest.theoretical.domain.port.QuestionVersions;
import com.aulaquest.theoretical.domain.rules.QuestionShapes;
import com.aulaquest.theoretical.domain.rules.QuestionType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * Lo que hace el alumno dentro de su intento: ver sus preguntas y guardar respuestas; y la revisión, del
 * alumno con el intento cerrado y del personal. El intento, su dueño y su estado los da {@code challenges}. De una
 * pregunta abierta, la clave es la rúbrica: la ve el personal y el alumno nunca.
 *
 * <p><b>Orden de los bloqueos:</b> ver las preguntas y guardar una respuesta piden primero el intento con
 * {@code AttemptLocks.lockOpen} (bloquea su fila en {@code challenges} y revisa que esté abierto y en hora) y
 * recién después leen o escriben las tablas de {@code theoretical}. Entregar y vencer bloquean el mismo intento
 * antes de corregir: una respuesta entra antes de la corrección o recibe 409 {@code attempt-closed}.
 */
@Service
public class AttemptContentService {

	private final AttemptLocks attemptLocks;
	private final AttemptDirectory attempts;
	private final AttemptQuestions attemptQuestions;
	private final QuestionVersions versions;
	private final Answers answers;
	private final TheoreticalGuard guard;
	private final Clock clock;

	public AttemptContentService(AttemptLocks attemptLocks, AttemptDirectory attempts, AttemptQuestions attemptQuestions,
			QuestionVersions versions, Answers answers, TheoreticalGuard guard, Clock clock) {
		this.attemptLocks = attemptLocks;
		this.attempts = attempts;
		this.attemptQuestions = attemptQuestions;
		this.versions = versions;
		this.answers = answers;
		this.guard = guard;
		this.clock = clock;
	}

	/** Las preguntas de su intento abierto, sin la clave. De otro alumno, 404; cerrado o vencido, 409. */
	@Transactional
	public List<AttemptQuestionView> questions(AuthenticatedUser user, UUID attemptId) {
		attemptLocks.lockOpen(attemptId, user.accountId());
		return views(attemptId, false, false);
	}

	/** Guarda (o reemplaza) la respuesta de una pregunta. Primero el bloqueo del intento; después la escritura. */
	@Transactional
	public SavedAnswer save(AuthenticatedUser user, UUID attemptId, int position, JsonNode answer) {
		attemptLocks.lockOpen(attemptId, user.accountId());
		AttemptQuestion asked = attemptQuestions.findByAttemptIdAndPosition(attemptId, position)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "El intento no tiene la pregunta " + position + "."));
		QuestionVersion version = versions.findById(asked.questionVersionId()).orElseThrow();
		JsonNode checked = QuestionShapes.answer(version.type(), version.payload(), answer);
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		Answer saved = answers.findByAttemptIdAndPosition(attemptId, position)
				.map(existing -> {
					existing.replace(checked, now);
					return existing;
				})
				.orElseGet(() -> new Answer(attemptId, position, checked, now));
		Answer stored = answers.saveAndFlush(saved);
		return new SavedAnswer(stored.position(), stored.savedAt());
	}

	/**
	 * La revisión. El dueño, con el intento cerrado: sus preguntas y respuestas, la clave y lo obtenido solo si
	 * {@code challenges} dice que la corrección es visible, y la devolución del docente si quedó corregido, se vea o
	 * no la corrección. En corrección: preguntas y respuestas, sin nada de eso. Abierto, 409. El personal con papel
	 * (o el administrador): todo, con la clave y también lo guardado sin publicar. Otro alumno, 404.
	 */
	@Transactional(readOnly = true)
	public Review review(AuthenticatedUser user, UUID attemptId) {
		AttemptView attempt = attempts.find(attemptId).orElseThrow(AttemptContentService::notFound);
		if (attempt.studentId().equals(user.accountId()) && user.has(TheoreticalPermissions.ATTEMPTS_SELF)) {
			if (attempt.status() == AttemptStatus.OPEN && !attempt.gradingPending()) {
				throw new ProblemException(ProblemType.CONFLICT, "La revisión se ve con el intento cerrado.");
			}
			boolean visible = attempts.correctionVisible(attemptId);
			// Lo guardado y sin publicar es del personal: el alumno lo ve recién con el intento corregido.
			boolean graded = attempt.status() == AttemptStatus.GRADED;
			return new Review(attemptId, visible, attempt.gradingPending(), views(attemptId, visible, graded).stream()
					.map(AttemptContentService::withoutRubric).toList());
		}
		if (user.has(TheoreticalPermissions.ATTEMPTS_SELF)) {
			throw notFound();
		}
		guard.require(attempt.cohortId(), user, TheoreticalAccess::canReadAttempts);
		return new Review(attemptId, true, attempt.gradingPending(), views(attemptId, true, true));
	}

	public record SavedAnswer(int position, Instant savedAt) {
	}

	public record Review(UUID attemptId, boolean correctionVisible, boolean gradingPending,
			List<AttemptQuestionView> questions) {
	}

	private List<AttemptQuestionView> views(UUID attemptId, boolean withCorrection, boolean withFeedback) {
		List<AttemptQuestion> asked = attemptQuestions.findByAttemptIdOrderByPosition(attemptId);
		Map<UUID, QuestionVersion> byId = new HashMap<>();
		versions.findByIdIn(asked.stream().map(AttemptQuestion::questionVersionId).toList())
				.forEach(version -> byId.put(version.id(), version));
		Map<Integer, Answer> given = new HashMap<>();
		answers.findByAttemptId(attemptId).forEach(answer -> given.put(answer.position(), answer));
		return asked.stream().map(question -> {
			QuestionVersion version = byId.get(question.questionVersionId());
			AttemptQuestionView view = AttemptQuestionView.forStudent(question, version.type(), version.statement(),
					version.payload(), given.get(question.position()));
			if (withCorrection) {
				view = view.withCorrection(question.earned(), version.answerKey());
			}
			return withFeedback ? view.withFeedback(question.feedback()) : view;
		}).toList();
	}

	/** Lo que sale hacia el alumno en la revisión: de una abierta, sin clave aunque la corrección sea visible. */
	private static AttemptQuestionView withoutRubric(AttemptQuestionView view) {
		if (view.type() != QuestionType.OPEN_ANSWER) {
			return view;
		}
		return new AttemptQuestionView(view.position(), view.type(), view.statement(), view.points(), view.payload(),
				view.answer(), view.earned(), null, view.feedback());
	}

	private static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe ese intento.");
	}
}
