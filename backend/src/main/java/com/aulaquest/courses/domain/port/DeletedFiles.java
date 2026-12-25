package com.aulaquest.courses.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.aulaquest.courses.domain.DeletedFile;

/** Los archivos borrados de la organización del hilo. */
public interface DeletedFiles {

	DeletedFile save(DeletedFile file);

	List<DeletedFile> findAll();

	void deleteByFileIdIn(Collection<UUID> ids);
}
