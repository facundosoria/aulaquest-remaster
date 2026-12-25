package com.aulaquest.courses.api;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.aulaquest.courses.application.ContentView;
import com.aulaquest.courses.application.FileDownloadService;
import com.aulaquest.courses.application.FileUploadService;
import com.aulaquest.courses.application.StorageView;
import com.aulaquest.courses.domain.CoursesPermissions;
import com.aulaquest.platform.spi.files.FileStore;
import com.aulaquest.platform.spi.files.FileTransfers;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Los archivos del material. Se bajan siempre como descarga y con sesión: no hay enlaces que anden sin entrar. */
@RestController
@RequestMapping("/api/v1/courses")
public class FileController {

	private static final Logger log = LoggerFactory.getLogger(FileController.class);

	private final FileDownloadService downloads;
	private final FileUploadService uploads;
	private final FileStore files;
	private final FileTransfers transfers;

	public FileController(FileDownloadService downloads, FileUploadService uploads, FileStore files,
			FileTransfers transfers) {
		this.uploads = uploads;
		this.downloads = downloads;
		this.files = files;
		this.transfers = transfers;
	}

	/** El cuerpo son los bytes del archivo, sin formulario: el tope de 20 MB está en {@code BodyLimitFilter}. */
	@RequirePermission(CoursesPermissions.CONTENTS_WRITE)
	@PostMapping(path = "/sections/{id}/files", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public ContentView upload(@PathVariable UUID id, @RequestParam String name, @RequestParam String title,
			HttpServletRequest request) throws IOException {
		return uploads.upload(CurrentUser.require(), id, name, title, request.getInputStream(),
				request.getContentLengthLong());
	}

	@RequirePermission(CoursesPermissions.CONTENTS_WRITE)
	@GetMapping("/cohorts/{cohortId}/storage")
	public StorageView storage(@PathVariable UUID cohortId) {
		return downloads.storage(CurrentUser.require(), cohortId);
	}

	@RequirePermission(CoursesPermissions.CONTENTS_READ)
	@GetMapping("/contents/{id}/file")
	public void download(@PathVariable UUID id, HttpServletResponse response) throws IOException {
		AuthenticatedUser user = CurrentUser.require();
		var file = downloads.find(user, id);
		// El lugar y el archivo, antes de escribir nada: hasta acá un error sale como cualquier otro.
		try (var transfer = transfers.download(user.accountId());
				InputStream content = transfer.limit(files.open(file.fileId()))) {
			// Sin charset: un texto puede venir en UTF-8 o en Windows-1252.
			response.setContentType(file.mediaType());
			response.setContentLengthLong(file.size());
			response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
					.filename(file.fileName(), StandardCharsets.UTF_8).build().toString());
			response.setHeader("X-Content-Type-Options", "nosniff");
			response.setHeader("Content-Security-Policy", "sandbox; default-src 'none'");
			response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
			// Si la bajada se corta quedan bytes sin mandar: así la conexión se cierra en el acto y no 60 s después.
			response.setHeader(HttpHeaders.CONNECTION, "close");
			try {
				content.transferTo(response.getOutputStream());
			}
			catch (IOException cut) {
				// Se fue quien bajaba o pasó el tiempo: con menos bytes que los anunciados, se corta la conexión.
				log.info("Bajada cortada: {}", cut.getClass().getName());
			}
		}
	}
}
