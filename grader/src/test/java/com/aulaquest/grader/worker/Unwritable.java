package com.aulaquest.grader.worker;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

/** Deja una carpeta sin permiso de crear archivos, hasta que se cierra. */
public final class Unwritable {

	private interface Restore {
		void run() throws IOException, InterruptedException;
	}

	private final Restore restore;

	public Unwritable(Path folder) throws IOException, InterruptedException {
		if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
			var before = Files.getPosixFilePermissions(folder);
			Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("r-xr-xr-x"));
			restore = () -> Files.setPosixFilePermissions(folder, before);
		} else {
			// Solo agrega y quita una negación: reescribir la lista entera desde Java pierde permisos heredables.
			String user = System.getProperty("user.name");
			icacls(folder, "/deny", user + ":(WD)");
			restore = () -> icacls(folder, "/remove:d", user);
		}
	}

	private static void icacls(Path folder, String action, String value) throws IOException, InterruptedException {
		Process process = new ProcessBuilder("icacls", folder.toString(), action, value)
				.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectErrorStream(true).start();
		if (process.waitFor() != 0) {
			throw new IOException("icacls no pudo cambiar los permisos.");
		}
	}

	public void restore() throws IOException, InterruptedException {
		restore.run();
	}
}
