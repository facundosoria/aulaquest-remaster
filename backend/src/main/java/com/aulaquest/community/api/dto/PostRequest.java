package com.aulaquest.community.api.dto;

import java.util.List;

import com.aulaquest.community.application.PostInput;

/**
 * Publicar o editar una pregunta: título de 10 a 255, cuerpo en Markdown de hasta 30.000 y hasta 5 etiquetas. Al
 * editar, lo que no viene queda como estaba.
 */
public record PostRequest(String title, String body, List<String> tags) {

	public PostInput input() {
		return new PostInput(title, body, tags);
	}
}
