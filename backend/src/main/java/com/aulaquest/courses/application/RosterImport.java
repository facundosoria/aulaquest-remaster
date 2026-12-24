package com.aulaquest.courses.application;

import java.util.List;

import com.aulaquest.courses.domain.rules.RosterCsv;

/**
 * Qué pasó (o pasaría) con un archivo. {@code rows} es la suma de las otras tres.
 *
 * @param duplicated repetidas en el archivo o que ya estaban en la lista
 * @param errors con el número de fila y un código, sin el contenido de la celda
 */
public record RosterImport(int rows, int added, int duplicated, int rejected, List<RosterCsv.RowError> errors) {
}
