package com.aulaquest.grader.archive;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Arma tars a mano, también los que ninguna herramienta escribiría. */
final class Tar {

	static final String ROOT = "cuenta-repo-abc123/";

	private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

	static Tar tar() {
		return new Tar();
	}

	/** Un archivo dentro de la carpeta de GitHub. */
	Tar file(String path, String content) {
		return entry('0', ROOT + path, content.getBytes(UTF_8));
	}

	Tar entry(char type, String name, byte[] content) {
		return entry(type, name, content, content.length);
	}

	/** @param declared el tamaño que dice el encabezado, que puede no ser el del contenido */
	Tar entry(char type, String name, byte[] content, long declared) {
		byte[] header = new byte[512];
		put(header, 0, name);
		put(header, 100, "0004755");
		put(header, 124, String.format("%011o", declared));
		put(header, 148, "        ");
		header[156] = (byte) type;
		put(header, 257, "ustar\000" + "00");
		int sum = 0;
		for (byte b : header) {
			sum += b & 0xff;
		}
		put(header, 148, String.format("%06o\000 ", sum));
		bytes.writeBytes(header);
		bytes.writeBytes(content);
		bytes.writeBytes(new byte[(512 - content.length % 512) % 512]);
		return this;
	}

	/** Pisa la marca de formato del primer encabezado y rehace su suma: un tar de GNU o anterior a POSIX. */
	static byte[] withMagic(byte[] archive, String magic) {
		byte[] changed = archive.clone();
		System.arraycopy(new byte[8], 0, changed, 257, 8);
		put(changed, 257, magic);
		System.arraycopy("        ".getBytes(ISO_8859_1), 0, changed, 148, 8);
		int sum = 0;
		for (int i = 0; i < 512; i++) {
			sum += changed[i] & 0xff;
		}
		put(changed, 148, String.format("%06o\000 ", sum));
		return changed;
	}

	/** Un encabezado PAX ({@code x} o {@code g}) con un registro. */
	Tar pax(char type, String key, String value) {
		String rest = " " + key + "=" + value + "\n";
		int length = rest.length() + 1;
		while (String.valueOf(length).length() + rest.length() != length) {
			length = String.valueOf(length).length() + rest.length();
		}
		return entry(type, "pax", (length + rest).getBytes(ISO_8859_1));
	}

	/** Sin el bloque final: un archivo cortado. */
	byte[] unfinished() {
		return bytes.toByteArray();
	}

	byte[] end() {
		byte[] body = unfinished();
		byte[] all = new byte[body.length + 1024];
		System.arraycopy(body, 0, all, 0, body.length);
		return all;
	}

	InputStream stream() {
		return new ByteArrayInputStream(end());
	}

	private static void put(byte[] header, int offset, String value) {
		byte[] raw = value.getBytes(ISO_8859_1);
		System.arraycopy(raw, 0, header, offset, Math.min(raw.length, header.length - offset));
	}
}
