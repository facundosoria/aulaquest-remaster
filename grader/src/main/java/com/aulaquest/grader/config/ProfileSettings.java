package com.aulaquest.grader.config;

/**
 * Qué corre un perfil en esta máquina y hasta dónde: la imagen, solo por digest, y el techo propio del worker, que
 * no se pasa aunque el monolito lo pida (criterio 29).
 */
public record ProfileSettings(String image, double maxCpus, int maxPids, int maxMemoryMb, int maxTimeoutSeconds) {
}
