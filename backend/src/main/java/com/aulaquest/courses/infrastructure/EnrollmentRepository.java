package com.aulaquest.courses.infrastructure;

import java.util.UUID;

import com.aulaquest.courses.domain.Enrollment;
import com.aulaquest.courses.domain.port.Enrollments;
import org.springframework.data.repository.Repository;

public interface EnrollmentRepository extends Repository<Enrollment, UUID>, Enrollments {
}
