package com.aulaquest.courses.infrastructure;

import java.util.UUID;

import com.aulaquest.courses.domain.EnrollmentWithdrawal;
import com.aulaquest.courses.domain.port.EnrollmentWithdrawals;
import org.springframework.data.repository.Repository;

public interface EnrollmentWithdrawalRepository extends Repository<EnrollmentWithdrawal, UUID>, EnrollmentWithdrawals {
}
