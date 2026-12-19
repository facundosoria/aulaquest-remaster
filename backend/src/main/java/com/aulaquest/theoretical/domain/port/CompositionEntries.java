package com.aulaquest.theoretical.domain.port;

import java.util.List;
import java.util.UUID;

import com.aulaquest.theoretical.domain.CompositionEntry;

/** Las entradas de una composición. Se reemplazan enteras: se borran y se vuelven a crear. */
public interface CompositionEntries {

	CompositionEntry save(CompositionEntry entry);

	List<CompositionEntry> findByCompositionIdOrderByPosition(UUID compositionId);

	void deleteByCompositionId(UUID compositionId);

	/** Para que la siguiente tanda de inserts no choque con los únicos de la que se borró. */
	void flush();
}
