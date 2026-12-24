package com.aulaquest.notifications.application;

import java.util.List;
import java.util.Optional;

import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.challenges.spi.event.AttemptCorrected;
import com.aulaquest.challenges.spi.event.AttemptGraded;
import com.aulaquest.challenges.spi.event.ChallengePublished;
import com.aulaquest.courses.spi.CohortDirectory;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.CohortSummary;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.notifications.domain.rules.NotificationKind;
import com.aulaquest.notifications.domain.rules.NotificationTexts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Los avisos que salen de {@code challenges}: un desafío publicado (a cada alumno validado de la cohorte), un
 * intento corregido y una nota que después cambió (a su alumno). Lo llaman los oyentes de {@code infrastructure} después del commit y en la
 * organización del evento; lo que falta (el título, el nombre de la cohorte) se le pregunta al dueño en ese
 * momento, no se confía en lo que traía el evento. Si el desafío o la cohorte ya no existen, no hay aviso: no se
 * inventa un texto.
 */
@Service
public class ChallengeNotices {

	private static final Logger log = LoggerFactory.getLogger(ChallengeNotices.class);

	private final ChallengeDirectory challenges;
	private final CohortDirectory cohorts;
	private final CohortRoster roster;
	private final FreshReads reads;
	private final Inbox inbox;

	public ChallengeNotices(ChallengeDirectory challenges, CohortDirectory cohorts, CohortRoster roster,
			FreshReads reads, Inbox inbox) {
		this.challenges = challenges;
		this.cohorts = cohorts;
		this.roster = roster;
		this.reads = reads;
		this.inbox = inbox;
	}

	/** Un aviso por cada alumno validado de la cohorte; el docente y los pendientes no reciben nada. */
	public int published(ChallengePublished event) {
		Published facts = reads.read(() -> {
			Optional<ChallengeSummary> challenge = challenges.find(event.challengeId());
			Optional<CohortSummary> cohort = cohorts.find(event.cohortId());
			if (challenge.isEmpty() || cohort.isEmpty()) {
				return null;
			}
			return new Published(challenge.get().title(), cohort.get().name(),
					roster.validatedStudents(event.cohortId()));
		});
		if (facts == null) {
			log.info("Sin aviso de desafío publicado: ya no existe el desafío {} o la cohorte {}", event.challengeId(),
					event.cohortId());
			return 0;
		}
		NotificationTexts.Text text = NotificationTexts.challengePublished(facts.cohortName(), facts.title());
		List<NotificationDraft> drafts = facts.students().stream()
				.map(student -> new NotificationDraft(NotificationKind.CHALLENGE_PUBLISHED, student.accountId(), null,
						event.challengeId(), event.cohortId(), event.challengeId(), text))
				.toList();
		return inbox.deliverAll(drafts);
	}

	/** Un aviso a su alumno, con el número de intento y el título, sin la nota. */
	public int graded(AttemptGraded event) {
		Optional<ChallengeSummary> challenge = reads.read(() -> challenges.find(event.challengeId()));
		if (challenge.isEmpty()) {
			log.info("Sin aviso de intento corregido: ya no existe el desafío {}", event.challengeId());
			return 0;
		}
		return inbox.deliver(new NotificationDraft(NotificationKind.ATTEMPT_GRADED, event.studentId(), null,
				event.attemptId(), event.cohortId(), event.attemptId(),
				NotificationTexts.attemptGraded(event.number(), challenge.get().title())));
	}

	/**
	 * Un aviso por cambio: la referencia es la revisión, así que dos correcciones del mismo intento avisan dos veces y
	 * el mismo evento repetido, una.
	 */
	public int corrected(AttemptCorrected event) {
		Optional<ChallengeSummary> challenge = reads.read(() -> challenges.find(event.challengeId()));
		if (challenge.isEmpty()) {
			log.info("Sin aviso de nota cambiada: ya no existe el desafío {}", event.challengeId());
			return 0;
		}
		return inbox.deliver(new NotificationDraft(NotificationKind.ATTEMPT_CORRECTED, event.studentId(), null,
				event.revisionId(), event.cohortId(), event.attemptId(),
				NotificationTexts.attemptCorrected(event.annulled(), challenge.get().title())));
	}

	private record Published(String title, String cohortName, List<RosterStudent> students) {
	}
}
