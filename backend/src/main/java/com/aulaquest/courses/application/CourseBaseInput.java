package com.aulaquest.courses.application;

/** Lo que se escribe de una materia. Los largos y lo obligatorio los revisa la entity. */
public record CourseBaseInput(String name, String shortName, String shortDescription, String longDescription) {
}
