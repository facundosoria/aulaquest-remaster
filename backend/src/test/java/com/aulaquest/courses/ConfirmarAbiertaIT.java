package com.aulaquest.courses;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.courses.spi.CohortMemberships;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.aulaquest.courses.Cursos.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code CohortMemberships.confirmOpen}: lo que usa el personal de otro módulo para escribir en una cohorte ordenado
 * contra su archivo. La activa pasa y queda tomada para compartir hasta el final de la transacción; la archivada, la
 * de otra organización y la que no existe no pasan. Que {@code community} responda 409 con eso lo prueba
 * {@code community.HoraDespuesDelBloqueoComunidadIT}.
 */
@IntegrationTest
class ConfirmarAbiertaIT {

	private final TestOrganizations organizations;
	private final Cursos cursos;
	private final CohortMemberships memberships;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	ConfirmarAbiertaIT(TestOrganizations organizations, AccountService accounts, OrganizationSettings settings,
			RestTestClient http, CohortMemberships memberships, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.cursos = new Cursos(accounts, settings, http);
		this.memberships = memberships;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	@Test
	void la_activa_pasa_y_queda_tomada_hasta_el_final_de_la_transaccion() {
		TestOrganization escuela = organizations.create();
		Cursos.Activa cohort = cursos.cohorteActiva(escuela, escuela.as(Role.PROFESSOR));

		boolean bloqueadaDurante = Boolean.TRUE.equals(TenantScope.call(escuela.id(), () -> transaction.execute(tx -> {
			assertThat(memberships.confirmOpen(cohort.id())).isTrue();
			return !seBloqueaParaActualizar(cohort.id());
		})));

		assertThat(bloqueadaDurante).as("un archivo no la toma mientras quien confirmó no termine").isTrue();
		assertThat(seBloqueaParaActualizar(cohort.id())).as("al terminar se suelta").isTrue();
	}

	@Test
	void la_archivada_la_de_otra_organizacion_y_la_que_no_existe_no_pasan() {
		TestOrganization escuela = organizations.create();
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		Cursos.Activa archivada = cursos.cohorteActiva(escuela, docente);
		post(docente, "/cohorts/{id}/archive", Map.of(), archivada.id()).expectStatus().isOk();
		Cursos.Activa activa = cursos.cohorteActiva(escuela, docente);
		TestOrganization otra = organizations.create();

		assertThat(confirmar(escuela, archivada.id())).isFalse();
		assertThat(confirmar(otra, activa.id())).isFalse();
		assertThat(confirmar(escuela, UUID.randomUUID())).isFalse();
		assertThat(confirmar(escuela, null)).isFalse();
	}

	@Test
	void sin_transaccion_o_sin_organizacion_no_consulta() {
		TestOrganization escuela = organizations.create();
		UUID cualquiera = UUID.randomUUID();

		assertThatThrownBy(() -> TenantScope.call(escuela.id(), () -> memberships.confirmOpen(cualquiera)))
				.isInstanceOf(IllegalTransactionStateException.class);
		assertThatThrownBy(() -> transaction.execute(tx -> memberships.confirmOpen(cualquiera)))
				.isInstanceOf(IllegalStateException.class);
	}

	private boolean confirmar(TestOrganization organization, UUID cohortId) {
		return Boolean.TRUE.equals(TenantScope.call(organization.id(),
				() -> transaction.execute(tx -> memberships.confirmOpen(cohortId))));
	}

	/** Si otra transacción toma la cohorte para actualizar sin esperar, como la toma el archivo. */
	private boolean seBloqueaParaActualizar(UUID cohortId) {
		TransactionTemplate otra = new TransactionTemplate(transaction.getTransactionManager());
		otra.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
		try {
			otra.executeWithoutResult(tx -> jdbc.queryForList(
					"SELECT id FROM courses_cohort WHERE id = ? FOR UPDATE NOWAIT", cohortId));
			return true;
		} catch (DataAccessException tomada) {
			return false;
		}
	}
}
