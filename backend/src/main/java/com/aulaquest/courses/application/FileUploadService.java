package com.aulaquest.courses.application;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

import com.aulaquest.courses.domain.CourseContent;
import com.aulaquest.courses.domain.rules.ContentText;
import com.aulaquest.platform.spi.files.FileStore;
import com.aulaquest.platform.spi.files.FileTransfers;
import com.aulaquest.platform.spi.files.FileType;
import com.aulaquest.platform.spi.files.FileTypes;
import com.aulaquest.platform.spi.files.StoredFile;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;

/**
 * Subir un archivo. Sin transacción propia: mientras llegan los bytes no hay una conexión a la base tomada ni la
 * cohorte bloqueada.
 */
@Service
public class FileUploadService {

	private final ContentService contents;
	private final FileStore files;
	private final FileTransfers transfers;

	public FileUploadService(ContentService contents, FileStore files, FileTransfers transfers) {
		this.contents = contents;
		this.files = files;
		this.transfers = transfers;
	}

	/** @param declaredBytes el largo que anuncia el pedido, o -1 */
	public ContentView upload(AuthenticatedUser user, UUID sectionId, String name, String title, InputStream body,
			long declaredBytes) throws IOException {
		String fileName = ContentText.fileName(name);
		ContentText.title(title);
		contents.checkFileFits(user, sectionId, declaredBytes);
		try (var transfer = transfers.upload(user.accountId())) {
			FileType[] type = new FileType[1];
			StoredFile stored = files.store(transfer.limit(body), CourseContent.MAX_FILE_BYTES,
					path -> type[0] = FileTypes.check(fileName, path));
			try {
				return contents.addFile(user, sectionId, title, stored, fileName, type[0]);
			}
			catch (RuntimeException rejected) {
				// Sin fila, el archivo no es de nadie.
				files.delete(stored.id());
				throw rejected;
			}
		}
	}
}
