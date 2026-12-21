package com.aulaquest.community.domain;

/** El estado de una publicación. Oculta, borrada y validada son banderas aparte: no son estados. */
public enum PostStatus {
	/** Recibe respuestas, comentarios y votos. */
	OPEN,
	/** No recibe respuestas; los comentarios y los votos siguen. */
	CLOSED,
	/** No recibe respuestas, comentarios ni votos, y su autor no la edita. */
	LOCKED
}
