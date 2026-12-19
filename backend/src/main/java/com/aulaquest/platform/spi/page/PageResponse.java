package com.aulaquest.platform.spi.page;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;

/** Una página de un listado, igual para todos los módulos. */
public record PageResponse<T>(List<T> items, int page, int size, long totalItems) {

	/** Tamaño máximo de página que acepta cualquier listado. */
	public static final int MAX_SIZE = 100;

	public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> toItem) {
		return new PageResponse<>(page.getContent().stream().map(toItem).toList(),
				page.getNumber(), page.getSize(), page.getTotalElements());
	}
}
