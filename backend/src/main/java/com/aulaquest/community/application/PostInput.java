package com.aulaquest.community.application;

import java.util.List;

/** Lo que llega para crear o editar una publicación, sin revisar. Al editar, lo que no viene queda como estaba. */
public record PostInput(String title, String body, List<String> tags) {
}
