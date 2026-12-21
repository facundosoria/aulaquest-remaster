package com.aulaquest.community.application;

/** Lo que llega para crear o editar un foro, sin revisar. Al editar, lo que no viene queda como estaba. */
public record ForumInput(String title, String description) {
}
