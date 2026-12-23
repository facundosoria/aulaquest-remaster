package com.aulaquest.theoretical.application;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.theoretical.domain.Answer;
import com.aulaquest.theoretical.domain.AttemptQuestion;
import com.aulaquest.theoretical.domain.QuestionVersion;
import com.aulaquest.theoretical.domain.rules.QuestionType;

/** Las abiertas de un intento que el alumno respondió: las que esperan al docente y las que él puntúa. */
final class OpenQuestions {

	private OpenQuestions() {
	}

	static List<AttemptQuestion> answered(List<AttemptQuestion> asked, List<QuestionVersion> versions,
			List<Answer> answers) {
		Set<UUID> open = versions.stream().filter(v -> v.type() == QuestionType.OPEN_ANSWER)
				.map(QuestionVersion::id).collect(Collectors.toSet());
		Set<Integer> written = answers.stream().filter(Answer::hasText).map(Answer::position).collect(Collectors.toSet());
		return asked.stream().filter(q -> open.contains(q.questionVersionId()) && written.contains(q.position())).toList();
	}
}
