package com.aulaquest.courses.infrastructure;

import java.util.UUID;

import com.aulaquest.courses.domain.CourseSection;
import com.aulaquest.courses.domain.port.Sections;
import org.springframework.data.repository.Repository;

public interface SectionRepository extends Repository<CourseSection, UUID>, Sections {
}
