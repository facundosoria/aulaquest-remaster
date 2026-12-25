package com.aulaquest.courses.domain.port;

import com.aulaquest.courses.domain.DeletedFile;

/** Los archivos borrados de la organización del hilo. */
public interface DeletedFiles {

	DeletedFile save(DeletedFile file);
}
