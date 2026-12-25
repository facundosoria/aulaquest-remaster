package com.aulaquest.platform.spi.files;

import java.util.Set;

/** La lista de lo que se acepta: cada tipo, con sus extensiones y el tipo de medio con el que se sirve. */
public enum FileType {
	PDF("application/pdf", "pdf"),
	DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx"),
	XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
	PPTX("application/vnd.openxmlformats-officedocument.presentationml.presentation", "pptx"),
	PNG("image/png", "png"),
	JPEG("image/jpeg", "jpg", "jpeg"),
	WEBP("image/webp", "webp"),
	CSV("text/csv", "csv"),
	TXT("text/plain", "txt"),
	MARKDOWN("text/markdown", "md", "markdown");

	private final String mediaType;
	private final Set<String> extensions;

	FileType(String mediaType, String... extensions) {
		this.mediaType = mediaType;
		this.extensions = Set.of(extensions);
	}

	public String mediaType() {
		return mediaType;
	}

	Set<String> extensions() {
		return extensions;
	}
}
