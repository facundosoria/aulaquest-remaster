package com.aulaquest.challenges.application;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.aulaquest.challenges.spi.ChallengeContent;
import com.aulaquest.challenges.spi.ChallengeKind;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.stereotype.Component;

/**
 * El contenido de cada tipo de desafío ({@link ChallengeContent}), uno por tipo. Se arma cuando ya
 * existen todos los beans: dos del mismo tipo frenan el arranque, salvo que uno sea {@code @Primary}
 * (gana ese: es el contenido de prueba de los tests). Un tipo sin contenido no frena el arranque:
 * publicar un desafío de ese tipo responde {@code content-not-ready} con {@code NO_CONTENT_MODULE}.
 */
@Component
class ChallengeContents implements SmartInitializingSingleton {

	private final ConfigurableListableBeanFactory beans;
	private volatile Map<ChallengeKind, ChallengeContent> byKind;

	ChallengeContents(ConfigurableListableBeanFactory beans) {
		this.beans = beans;
	}

	@Override
	public void afterSingletonsInstantiated() {
		List<Candidate> candidates = new ArrayList<>();
		for (String name : beans.getBeanNamesForType(ChallengeContent.class)) {
			ChallengeContent content = beans.getBean(name, ChallengeContent.class);
			candidates.add(new Candidate(name, content, beans.getMergedBeanDefinition(name).isPrimary()));
		}
		byKind = resolve(candidates);
	}

	Optional<ChallengeContent> forKind(ChallengeKind kind) {
		Map<ChallengeKind, ChallengeContent> resolved = byKind;
		if (resolved == null) {
			throw new IllegalStateException("El contenido de los desafíos todavía no está armado");
		}
		return Optional.ofNullable(resolved.get(kind));
	}

	/** Un bean de contenido, con su nombre y si es {@code @Primary}. */
	record Candidate(String name, ChallengeContent content, boolean primary) {
	}

	/** El que vale para cada tipo; dos del mismo tipo sin uno solo {@code @Primary} lanzan {@link IllegalStateException}. */
	static Map<ChallengeKind, ChallengeContent> resolve(List<Candidate> candidates) {
		Map<ChallengeKind, List<Candidate>> grouped = new EnumMap<>(ChallengeKind.class);
		for (Candidate candidate : candidates) {
			grouped.computeIfAbsent(candidate.content().kind(), kind -> new ArrayList<>()).add(candidate);
		}
		Map<ChallengeKind, ChallengeContent> chosen = new EnumMap<>(ChallengeKind.class);
		for (Map.Entry<ChallengeKind, List<Candidate>> entry : grouped.entrySet()) {
			List<Candidate> found = entry.getValue();
			List<Candidate> primary = found.stream().filter(Candidate::primary).toList();
			if (found.size() == 1) {
				chosen.put(entry.getKey(), found.getFirst().content());
			} else if (primary.size() == 1) {
				chosen.put(entry.getKey(), primary.getFirst().content());
			} else {
				throw new IllegalStateException("Hay " + found.size() + " contenidos para " + entry.getKey() + ": "
						+ found.stream().map(Candidate::name).toList() + ". Tiene que haber uno, o uno solo @Primary.");
			}
		}
		return Map.copyOf(chosen);
	}
}
