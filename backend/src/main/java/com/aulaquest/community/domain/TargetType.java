package com.aulaquest.community.domain;

/** Sobre qué cae un voto, un reporte o una acción de moderación. Los votos solo caen en publicaciones y respuestas. */
public enum TargetType {
	POST,
	ANSWER,
	COMMENT
}
