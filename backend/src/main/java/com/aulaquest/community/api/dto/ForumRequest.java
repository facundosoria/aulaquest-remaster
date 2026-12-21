package com.aulaquest.community.api.dto;

import com.aulaquest.community.application.ForumInput;

/** Crear o editar un foro: título de 1 a 150 y descripción de hasta 400. Al editar, lo que no viene queda como estaba. */
public record ForumRequest(String title, String description) {

	public ForumInput input() {
		return new ForumInput(title, description);
	}
}
