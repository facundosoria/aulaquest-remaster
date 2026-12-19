package com.aulaquest.courses.infrastructure;

import java.util.UUID;

import com.aulaquest.courses.domain.CourseBase;
import com.aulaquest.courses.domain.port.CourseBases;
import org.springframework.data.repository.Repository;

public interface CourseBaseRepository extends Repository<CourseBase, UUID>, CourseBases {
}
