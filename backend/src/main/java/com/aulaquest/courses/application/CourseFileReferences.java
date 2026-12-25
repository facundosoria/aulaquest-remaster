package com.aulaquest.courses.application;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.courses.domain.DeletedFile;
import com.aulaquest.courses.domain.port.Contents;
import com.aulaquest.courses.domain.port.DeletedFiles;
import com.aulaquest.platform.spi.files.FileReferences;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los archivos del material, para la limpieza de {@code platform}. Todo, de la organización del hilo. */
@Service
public class CourseFileReferences implements FileReferences {

	private final Contents contents;
	private final DeletedFiles deletedFiles;

	public CourseFileReferences(Contents contents, DeletedFiles deletedFiles) {
		this.contents = contents;
		this.deletedFiles = deletedFiles;
	}

	@Override
	@Transactional(readOnly = true)
	public Set<UUID> inUse() {
		return Set.copyOf(contents.findFileIds());
	}

	@Override
	@Transactional(readOnly = true)
	public Map<UUID, Instant> deleted() {
		return deletedFiles.findAll().stream().collect(Collectors.toMap(DeletedFile::fileId, DeletedFile::deletedAt));
	}

	@Override
	@Transactional
	public void forget(Collection<UUID> ids) {
		deletedFiles.deleteByFileIdIn(ids);
	}
}
