package com.aulaquest.challenges;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeContent;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ClosedBy;
import com.aulaquest.challenges.spi.GradingStart;
import com.aulaquest.challenges.spi.OpenAttempt;
import org.springframework.beans.factory.ObjectProvider;

/**
 * El contenido de prueba de tipo {@code PRACTICAL}: igual al teórico ({@link DesafiosIT.Contenido}), {@code @Primary}
 * y programable por desafío (listo o no, la nota de cada intento, si la nota está al entregar o queda en corrección).
 * Lo que nadie programó lo hace el contenido real de {@code practical}, si hay. Es otra clase y no otro bean de
 * {@code DesafiosIT.Contenido} porque los tests piden ese por su tipo. Lo usan los tests de {@code challenges} y los
 * que necesitan un desafío práctico publicado sin GitHub.
 */
public final class ContenidoPractico implements ChallengeContent {

	private final DesafiosIT.Contenido programable;

	public ContenidoPractico(ObjectProvider<ChallengeContent> todos) {
		this.programable = new DesafiosIT.Contenido(todos, ChallengeKind.PRACTICAL, this);
	}

	/** Desde acá, ese desafío lo atiende este contenido: listo, con nota 100 y al entregar, salvo que se diga otra cosa. */
	public DesafiosIT.Contenido.Programa programar(UUID challengeId) {
		return programable.programar(challengeId);
	}

	@Override
	public ChallengeKind kind() {
		return programable.kind();
	}

	@Override
	public Optional<String> notReadyReason(UUID challengeId) {
		return programable.notReadyReason(challengeId);
	}

	@Override
	public void freeze(UUID challengeId) {
		programable.freeze(challengeId);
	}

	@Override
	public void prepare(OpenAttempt attempt) {
		programable.prepare(attempt);
	}

	@Override
	public GradingStart startGrading(UUID attemptId, ClosedBy by) {
		return programable.startGrading(attemptId, by);
	}

	@Override
	public BigDecimal grade(UUID attemptId) {
		return programable.grade(attemptId);
	}
}
