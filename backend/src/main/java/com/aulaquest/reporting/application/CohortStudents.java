package com.aulaquest.reporting.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.reporting.domain.StudentActivity;
import com.aulaquest.reporting.domain.port.StudentActivities;
import com.aulaquest.reporting.domain.risk.StudentProgress;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los alumnos de una cohorte con su actividad. El padrón lo dice {@code courses} en el momento: los
 * validados y sin retirar, en el orden en que se inscribieron. La actividad de alguien que ya no la
 * cursa queda guardada pero no aparece.
 */
@Component
class CohortStudents {

	private final CohortRoster roster;
	private final StudentActivities activities;

	CohortStudents(CohortRoster roster, StudentActivities activities) {
		this.roster = roster;
		this.activities = activities;
	}

	@Transactional(readOnly = true)
	List<StudentLine> of(UUID cohortId) {
		var students = roster.validatedStudents(cohortId);
		if (students.isEmpty()) {
			return List.of();
		}
		Map<UUID, StudentActivity> byAccount = activities.findByCohortId(cohortId).stream()
				.collect(Collectors.toMap(StudentActivity::accountId, Function.identity()));
		return students.stream().map(student -> {
			StudentActivity activity = byAccount.get(student.accountId());
			return new StudentLine(student, activity == null ? StudentProgress.withoutActivity(student.enrolledAt())
					: activity.progress(student.enrolledAt()));
		}).toList();
	}
}
