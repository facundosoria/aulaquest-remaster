package com.aulaquest.community.domain;

/**
 * Las pestañas del listado de publicaciones, como las del viejo
 * ({@code services/community/src/main/java/ar/edu/utn/frc/tup/p4/community/posts/domain/FeedTab.java:9-15} y
 * {@code posts/repositories/FeedRepository.java:244-267}): lo último primero, las que nadie respondió y las más
 * votadas.
 */
public enum FeedTab {
	/** Lo último primero. Es la de por defecto. */
	RECENT,
	/** Las que no tienen respuestas, lo último primero. */
	UNANSWERED,
	/** Las de mayor puntaje primero. */
	POPULAR
}
