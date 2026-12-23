package com.aulaquest.grader.archive;

/** Los tars de {@link Tar} para los tests de otros paquetes. */
public final class Tars {

	private Tars() {
	}

	/** Un tar con un archivo, dentro de la carpeta que agrega GitHub. */
	public static byte[] of(String path, String content) {
		return Tar.tar().file(path, content).end();
	}

	public static byte[] withSymlink() {
		return Tar.tar().entry('2', Tar.ROOT + "enlace", new byte[0]).end();
	}
}
