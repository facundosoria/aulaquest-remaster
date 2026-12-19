package com.aulaquest.platform.spi.page;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** El pedido de una página, con los mismos límites en todos los listados. */
public final class Pages {

	private Pages() {
	}

	/** @param sort el orden lo decide cada listado; tiene que terminar en algo único para que sea estable */
	public static Pageable request(int page, int size, Sort sort) {
		if (page < 0 || size < 1 || size > PageResponse.MAX_SIZE) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"La página empieza en 0 y el tamaño va de 1 a " + PageResponse.MAX_SIZE + ".");
		}
		// La base recibe el desde y el hasta como int: más allá, JPA lanza y sería un 500.
		if (((long) page + 1) * size > Integer.MAX_VALUE) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"La página pide filas más allá de la " + Integer.MAX_VALUE + ".");
		}
		return PageRequest.of(page, size, sort);
	}
}
