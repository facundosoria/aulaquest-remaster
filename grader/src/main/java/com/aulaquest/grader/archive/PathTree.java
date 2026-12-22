package com.aulaquest.grader.archive;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Las rutas ya vistas, con sus carpetas, buscadas sin distinguir mayúsculas: en Windows y en macOS {@code Src/a} y
 * {@code src/A} son el mismo archivo. Los nombres llegan ya revisados (solo ASCII), así que no hay además formas
 * distintas de Unicode para un mismo nombre.
 */
final class PathTree {

	private record Node(String path, boolean file) {
	}

	private final Map<String, Node> nodes = new HashMap<>();

	/** Anota la ruta; falso si repite un archivo, mezcla archivo con carpeta o cambia las mayúsculas de otra. */
	boolean add(List<String> segments, boolean file) {
		for (int length = 1; length <= segments.size(); length++) {
			String path = String.join("/", segments.subList(0, length));
			boolean isFile = file && length == segments.size();
			Node before = nodes.putIfAbsent(path.toLowerCase(Locale.ROOT), new Node(path, isFile));
			if (before != null && (!before.path().equals(path) || before.file() || isFile)) {
				return false;
			}
		}
		return true;
	}

	/** Si un archivo en esa ruta pisaría o chocaría con algo de lo anotado. */
	boolean clashes(List<String> segments) {
		for (int length = 1; length <= segments.size(); length++) {
			String path = String.join("/", segments.subList(0, length));
			Node node = nodes.get(path.toLowerCase(Locale.ROOT));
			if (node == null) {
				return false;
			}
			if (!node.path().equals(path) || node.file() || length == segments.size()) {
				return true;
			}
		}
		return false;
	}
}
