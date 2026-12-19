package com.aulaquest.reporting.infrastructure;

import java.util.UUID;

import com.aulaquest.reporting.domain.StudentActivity;
import com.aulaquest.reporting.domain.port.StudentActivities;
import org.springframework.data.repository.Repository;

public interface StudentActivityRepository extends Repository<StudentActivity, UUID>, StudentActivities {
}
