package com.aulaquest.grader.archive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Un enlace a una carpeta: en Windows una juntura, que se crea sin permisos especiales; en el resto, un enlace. */
public final class Links {

	private Links() {
	}

	public static void directory(Path link, Path target) throws IOException, InterruptedException {
		if (System.getProperty("os.name").startsWith("Windows")) {
			Process process = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString())
					.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectErrorStream(true).start();
			if (process.waitFor() != 0) {
				throw new IOException("No se pudo crear la juntura.");
			}
		} else {
			Files.createSymbolicLink(link, target);
		}
	}
}
