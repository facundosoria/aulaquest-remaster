package com.aulaquest.challenges.application;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.domain.ChallengesPermissions;
import com.aulaquest.challenges.domain.port.Attempts;
import com.aulaquest.challenges.domain.port.Challenges;
import com.aulaquest.courses.spi.CohortRoster;
import com.aulaquest.courses.spi.FinalStatuses;
import com.aulaquest.courses.spi.RosterStudent;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/** La fila propia de la planilla pide solo a ese alumno. */
@IntegrationTest
class FilaPropiaIT {

	@Autowired
	private TestOrganizations organizations;
	@Autowired
	private Challenges challenges;
	@Autowired
	private Attempts attempts;
	@Autowired
	private ChallengesGuard guard;
	@Autowired
	private CohortRoster roster;
	@Autowired
	private FinalStatuses finalStatuses;

	/** Con un padrón que no deja leerlo entero, responde igual. */
	@Test
	void la_fila_propia_no_lee_todo_el_padron() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		CohortRoster soloUno = new CohortRoster() {
			@Override
			public List<RosterStudent> validatedStudents(UUID cohortId) {
				throw new AssertionError("leyó todo el padrón");
			}

			@Override
			public Optional<RosterStudent> validatedStudent(UUID cohortId, UUID accountId) {
				return roster.validatedStudent(cohortId, accountId);
			}
		};
		GradesheetService gradesheet = new GradesheetService(challenges, attempts, guard, soloUno, finalStatuses);
		AuthenticatedUser student = new AuthenticatedUser(curso.alumnoId(), curso.escuela().id(), UUID.randomUUID(),
				Role.STUDENT.name(), Set.of(ChallengesPermissions.ATTEMPTS_SELF), false);

		assertThat(TenantScope.call(curso.escuela().id(), () -> gradesheet.mine(student, curso.cohorte().id()))
				.accountId()).isEqualTo(curso.alumnoId());
	}
}
