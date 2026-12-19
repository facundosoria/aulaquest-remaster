package com.aulaquest.theoretical.domain.port;

import java.util.List;
import java.util.UUID;

import com.aulaquest.theoretical.domain.CompositionPool;

/** Los grupos de una composición. Se reemplazan enteros: se borran y se vuelven a crear. */
public interface CompositionPools {

	CompositionPool save(CompositionPool pool);

	List<CompositionPool> findByCompositionId(UUID compositionId);

	void deleteByCompositionId(UUID compositionId);
}
