package com.aulaquest.challenges;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.challenges.spi.ChallengeResultStatus;
import com.aulaquest.challenges.spi.ChallengeResults;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.challenges.spi.StudentChallengeResult;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/** {@code ChallengeResults.ofStudent} y {@code ChallengeDirectory.inCohort} ({@code roadmap/T4}). */
@IntegrationTest
class ChallengeResultsIT {

	private final TestOrganizations organizations;
	private final DesafiosIT.Contenido contenido;
	private final ChallengeResults results;
	private final ChallengeDirectory directory;

	@Autowired
	ChallengeResultsIT(TestOrganizations organizations, DesafiosIT.Contenido contenido, ChallengeResults results,
			ChallengeDirectory directory) {
		this.organizations = organizations;
		this.contenido = contenido;
		this.results = results;
		this.directory = directory;
	}

	@Test
	void da_el_estado_y_la_xp_de_cada_desafio_del_alumno() {
		TestOrganization escuela = organizations.create();
		Desafios.Curso curso = Desafios.curso(escuela);
		UUID aprobado = publicado(curso, contenido, Map.of("retries", 1, "xp", 1000), 50, 80);
		UUID desaprobado = publicado(curso, contenido, Map.of(), 30);
		UUID sinIntentos = publicado(curso, contenido, Map.of());
		intentar(curso.alumno(), aprobado);
		intentar(curso.alumno(), aprobado);
		intentar(curso.alumno(), desaprobado);

		assertThat(TenantScope.call(escuela.id(), () -> results.ofStudent(curso.cohorte().id(), curso.alumnoId())))
				.containsExactlyInAnyOrder(new StudentChallengeResult(aprobado, ChallengeResultStatus.PASSED, 800),
						new StudentChallengeResult(desaprobado, ChallengeResultStatus.FAILED, 0));
		// Otro alumno de la misma cohorte no ve nada del primero; otra organización, tampoco.
		assertThat(TenantScope.call(escuela.id(),
				() -> results.ofStudent(curso.cohorte().id(), escuela.user(Role.PROFESSOR).id()))).isEmpty();
		assertThat(TenantScope.call(organizations.create().id(),
				() -> results.ofStudent(curso.cohorte().id(), curso.alumnoId()))).isEmpty();

		assertThat(TenantScope.call(escuela.id(), () -> directory.inCohort(curso.cohorte().id())))
				.extracting(ChallengeSummary::id).containsExactly(aprobado, desaprobado, sinIntentos);
		assertThat(TenantScope.call(organizations.create().id(), () -> directory.inCohort(curso.cohorte().id())))
				.isEmpty();
	}
}
