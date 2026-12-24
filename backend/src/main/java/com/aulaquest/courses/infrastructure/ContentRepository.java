package com.aulaquest.courses.infrastructure;

import java.util.UUID;

import com.aulaquest.courses.domain.CourseContent;
import com.aulaquest.courses.domain.port.Contents;
import org.springframework.data.repository.Repository;

public interface ContentRepository extends Repository<CourseContent, UUID>, Contents {
}
