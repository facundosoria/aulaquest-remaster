package com.aulaquest.platform.spi.files;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

import com.aulaquest.platform.spi.error.ProblemException;

/**
 * El único punto que decide qué archivo se acepta: su extensión tiene que estar en la lista ({@link FileType}) y lo que
 * trae tiene que ser de ese tipo. Lo que declara quien lo manda no se mira.
 *
 * <p>De PDF e imágenes se miran los primeros bytes; de Office, el ZIP entero ({@link OfficeDocument}); un texto tiene
 * que ser UTF-8 o, si no es UTF-8 válido, Windows-1252 (lo que guarda Excel en castellano), sin caracteres de control.
 */
public final class FileTypes {

	private FileTypes() {
	}

	/**
	 * @param fileName el nombre original: solo se le lee la extensión
	 * @param content el archivo ya recibido
	 * @throws ProblemException {@link FileProblem#FILE_TYPE_NOT_ALLOWED}
	 */
	public static FileType check(String fileName, Path content) {
		FileType type = byExtension(fileName);
		boolean matches;
		try {
			matches = switch (type) {
				case PDF -> startsWith(content, 0, '%', 'P', 'D', 'F', '-');
				case PNG -> startsWith(content, 0, 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n');
				case JPEG -> startsWith(content, 0, 0xFF, 0xD8, 0xFF);
				case WEBP -> startsWith(content, 0, 'R', 'I', 'F', 'F') && startsWith(content, 8, 'W', 'E', 'B', 'P');
				case DOCX, XLSX, PPTX -> startsWith(content, 0, 'P', 'K', 3, 4) && OfficeDocument.is(type, content);
				case CSV, TXT, MARKDOWN -> isText(content);
			};
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		if (!matches) {
			throw rejected();
		}
		return type;
	}

	private static FileType byExtension(String fileName) {
		if (fileName != null) {
			String extension = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
			if (fileName.lastIndexOf('.') >= 0) {
				return Arrays.stream(FileType.values()).filter(type -> type.extensions().contains(extension))
						.findFirst().orElseThrow(FileTypes::rejected);
			}
		}
		throw rejected();
	}

	private static boolean startsWith(Path content, int offset, int... expected) throws IOException {
		try (InputStream in = Files.newInputStream(content)) {
			byte[] head = in.readNBytes(offset + expected.length);
			if (head.length < offset + expected.length) {
				return false;
			}
			for (int i = 0; i < expected.length; i++) {
				if (head[offset + i] != (byte) expected[i]) {
					return false;
				}
			}
			return true;
		}
	}

	private enum Text {
		PLAIN, NOT_PLAIN, NOT_IN_CHARSET
	}

	/**
	 * Windows-1252 se prueba solo cuando el archivo no es UTF-8: uno válido con un control se rechaza, y leído de otra
	 * forma ese control pasaría por dos letras.
	 */
	private static boolean isText(Path content) throws IOException {
		Text text = read(content, StandardCharsets.UTF_8);
		if (text == Text.NOT_IN_CHARSET) {
			text = read(content, Charset.forName("windows-1252"));
		}
		return text == Text.PLAIN;
	}

	/** Plano: no vacío y sin más controles que tabulador, salto de línea, retorno y salto de página. */
	private static Text read(Path content, Charset charset) throws IOException {
		var decoder = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
				.onUnmappableCharacter(CodingErrorAction.REPORT);
		try (Reader reader = new InputStreamReader(Files.newInputStream(content), decoder)) {
			char[] block = new char[8192];
			boolean any = false;
			boolean controls = false;
			// Hasta el final aunque ya haya un control: lo que sigue decide si la codificación es esta.
			for (int read = reader.read(block); read >= 0; read = reader.read(block)) {
				for (int i = 0; i < read; i++) {
					controls |= Character.isISOControl(block[i]) && "\t\n\r\f".indexOf(block[i]) < 0;
				}
				any |= read > 0;
			}
			return any && !controls ? Text.PLAIN : Text.NOT_PLAIN;
		}
		catch (CharacterCodingException invalid) {
			return Text.NOT_IN_CHARSET;
		}
	}

	private static ProblemException rejected() {
		return new ProblemException(FileProblem.FILE_TYPE_NOT_ALLOWED,
				"Se aceptan PDF, DOCX, XLSX, PPTX, PNG, JPEG, WEBP, CSV, TXT y Markdown, sin macros ni enlaces a datos "
						+ "externos, y el contenido tiene que ser el de la extensión.");
	}
}
