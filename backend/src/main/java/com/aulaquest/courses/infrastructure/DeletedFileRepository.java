package com.aulaquest.courses.infrastructure;

import java.util.UUID;

import com.aulaquest.courses.domain.DeletedFile;
import com.aulaquest.courses.domain.port.DeletedFiles;
import org.springframework.data.repository.Repository;

public interface DeletedFileRepository extends Repository<DeletedFile, UUID>, DeletedFiles {
}
