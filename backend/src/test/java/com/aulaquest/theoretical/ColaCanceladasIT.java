package com.aulaquest.theoretical;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.entregar;
import static com.aulaquest.challenges.Desafios.get;
import static org.assertj.core.api.Assertions.assertThat;

/** La lista de pendientes no pregunta por las canceladas de a una ({@code theoretical-correccion/T8}). */
@IntegrationTest
class ColaCanceladasIT {

	private final TestOrganizations organizations;
	private final EntityManagerFactory entityManagers;
	private final Desafios desafios;

	@Autowired
	ColaCanceladasIT(TestOrganizations organizations, EntityManagerFactory entityManagers, AccountService accounts,
			RestTestClient http) {
		this.organizations = organizations;
		this.entityManagers = entityManagers;
		this.desafios = new Desafios(accounts, http);
	}

	@Test
	void una_o_varias_canceladas_son_las_mismas_consultas() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID pendiente = Corregibles.enCorreccion(curso, Map.of());

		cancelar(curso, "Uno", 1);
		long conUna = consultas(curso);
		cancelar(curso, "Varias", 3);

		assertThat(consultas(curso)).isEqualTo(conUna);
		Map<String, Object> lista = lista(curso);
		assertThat(lista).containsEntry("totalItems", 1);
		assertThat(lista.get("items")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
				.singleElement().asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
				.containsEntry("attemptId", pendiente.toString());
	}

	/** Otro alumno entrega, lo retiran y vuelve a entregar: sus correcciones quedan sin {@code done_at}. */
	private void cancelar(Desafios.Curso curso, String apellido, int cantidad) {
		Desafios.Cuenta cuenta = desafios.cuenta(curso.escuela(), Role.STUDENT, apellido);
		UUID inscripcion = Desafios.validado(curso.docente(), cuenta.client(), curso.cohorte(), "L-" + apellido);
		Desafios.Curso suyo = new Desafios.Curso(curso.escuela(), curso.docente(), curso.cohorte(), cuenta.client(),
				cuenta.id(), inscripcion);
		List<UUID> intentos = IntStream.range(0, cantidad)
				.mapToObj(i -> Corregibles.enCorreccion(suyo, Map.of()))
				.toList();
		Desafios.retirar(curso.docente(), inscripcion);
		intentos.forEach(intento -> entregar(cuenta.client(), intento).expectStatus().isOk());
	}

	/** El mínimo de tres pedidos: una tarea de fondo puede sumar consultas, no restarlas. */
	private long consultas(Desafios.Curso curso) {
		Statistics statistics = entityManagers.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		try {
			return LongStream.range(0, 3).map(i -> {
				long antes = statistics.getPrepareStatementCount();
				lista(curso);
				return statistics.getPrepareStatementCount() - antes;
			}).min().orElseThrow();
		} finally {
			statistics.setStatisticsEnabled(false);
		}
	}

	private static Map<String, Object> lista(Desafios.Curso curso) {
		RestTestClient docente = curso.docente();
		return body(get(docente, Teorico.BASE + "/cohorts/" + curso.cohorte().id() + "/gradings")
				.expectStatus().isOk());
	}
}
