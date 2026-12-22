package com.aulaquest.grading.application;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import com.aulaquest.grading.domain.rules.RequestLimits;
import com.aulaquest.grading.spi.GradingSources;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Los {@link GradingSources} de la aplicación, por {@code requester}. Se arma al arrancar: un nombre que no es de
 * 1 a 30 letras minúsculas, o dos con el mismo nombre, frenan el arranque.
 */
@Component
public class SourcesDirectory {

	private final Map<String, GradingSources> byRequester;

	public SourcesDirectory(ObjectProvider<GradingSources> all) {
		Map<String, GradingSources> found = new HashMap<>();
		for (GradingSources sources : all.orderedStream().toList()) {
			String requester;
			try {
				requester = RequestLimits.requester(sources.requester());
			} catch (IllegalArgumentException e) {
				throw new IllegalStateException(sources.getClass().getName() + " no tiene un requester válido: "
						+ e.getMessage(), e);
			}
			GradingSources previous = found.putIfAbsent(requester, sources);
			if (previous != null) {
				throw new IllegalStateException("Dos GradingSources con el requester '" + requester + "': "
						+ previous.getClass().getName() + " y " + sources.getClass().getName() + ".");
			}
		}
		this.byRequester = Map.copyOf(found);
	}

	public Optional<GradingSources> find(String requester) {
		return Optional.ofNullable(byRequester.get(requester));
	}

	/** @throws IllegalArgumentException si nadie encola con ese nombre */
	void require(String requester) {
		if (!byRequester.containsKey(requester)) {
			throw new IllegalArgumentException("No hay un GradingSources con el requester '" + requester + "'.");
		}
	}
}
