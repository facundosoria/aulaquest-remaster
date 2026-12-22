package com.aulaquest.testsupport;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.ModelPrompt;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.domain.port.ProviderFailure;
import com.aulaquest.ai.domain.rules.FailureKind;

/**
 * El proveedor de prueba: responde lo que le programen, en orden, y anota cada pedido que recibió. Sin nada
 * programado responde siempre lo mismo. Vive en el contexto compartido: cada test empieza con {@link #reset}.
 */
public class ScriptedModelProvider implements ModelProvider {

	public static final ModelAnswer DEFAULT = new ModelAnswer("Respuesta de prueba.", 10, 5);

	private record Step(ModelAnswer answer, FailureKind failure, Duration delay) {
	}

	private final Deque<Step> steps = new ArrayDeque<>();
	private final List<ModelPrompt> prompts = new ArrayList<>();

	public synchronized void answer(ModelAnswer answer) {
		steps.add(new Step(answer, null, Duration.ZERO));
	}

	/** Responde después de {@code delay}; si el plazo de la llamada es menor, es una falla por plazo. */
	public synchronized void answerAfter(Duration delay, ModelAnswer answer) {
		steps.add(new Step(answer, null, delay));
	}

	public synchronized void fail(FailureKind failure) {
		steps.add(new Step(null, failure, Duration.ZERO));
	}

	public synchronized List<ModelPrompt> prompts() {
		return List.copyOf(prompts);
	}

	public synchronized void reset() {
		steps.clear();
		prompts.clear();
	}

	@Override
	public String id() {
		return "scripted";
	}

	@Override
	public ModelAnswer complete(ModelPrompt prompt, Duration timeout) throws ProviderFailure {
		Step step = next(prompt);
		boolean late = step.delay().compareTo(timeout) > 0;
		sleep(late ? timeout : step.delay());
		if (late) {
			throw new ProviderFailure(FailureKind.TIMEOUT);
		}
		if (step.failure() != null) {
			throw new ProviderFailure(step.failure());
		}
		return step.answer();
	}

	private synchronized Step next(ModelPrompt prompt) {
		prompts.add(prompt);
		Step step = steps.poll();
		return step != null ? step : new Step(DEFAULT, null, Duration.ZERO);
	}

	private static void sleep(Duration time) throws ProviderFailure {
		try {
			Thread.sleep(time);
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			throw new ProviderFailure(FailureKind.TIMEOUT);
		}
	}
}
