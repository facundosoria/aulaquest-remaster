package com.aulaquest.challenges;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptView;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static com.aulaquest.challenges.Desafios.id;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;

/** {@code AttemptDirectory.findAll} ({@code theoretical-correccion/T8}). */
@IntegrationTest
class IntentosPorLoteIT {

	private final TestOrganizations organizations;
	private final AttemptDirectory directory;
	private final EntityManagerFactory entityManagers;
	private final DesafiosIT.Contenido contenido;

	@Autowired
	IntentosPorLoteIT(TestOrganizations organizations, AttemptDirectory directory,
			EntityManagerFactory entityManagers, DesafiosIT.Contenido contenido) {
		this.organizations = organizations;
		this.directory = directory;
		this.entityManagers = entityManagers;
		this.contenido = contenido;
	}

	@Test
	void trae_los_pedidos_de_la_organizacion_del_hilo_y_ninguno_de_otra() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		Desafios.Curso ajeno = Desafios.curso(organizations.create());
		UUID uno = abierto(curso);
		UUID dos = abierto(curso);
		UUID deOtra = abierto(ajeno);
		List<UUID> pedidos = List.of(uno, deOtra, dos, UUID.randomUUID());

		assertThat(buscar(curso, pedidos)).extracting(AttemptView::attemptId).containsExactlyInAnyOrder(uno, dos);
		assertThat(buscar(ajeno, pedidos)).extracting(AttemptView::attemptId).containsExactly(deOtra);
		assertThat(buscar(curso, List.of(uno)))
				.containsExactly(TenantScope.call(curso.escuela().id(), () -> directory.find(uno)).orElseThrow());
	}

	/** Más ids que los parámetros que admite una consulta de PostgreSQL. */
	@Test
	void admite_mas_ids_que_los_parametros_de_una_consulta() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = abierto(curso);
		List<UUID> pedidos = new ArrayList<>();
		for (int i = 0; i < 70_000; i++) {
			pedidos.add(UUID.randomUUID());
		}
		pedidos.add(intento);

		assertThat(buscar(curso, pedidos)).extracting(AttemptView::attemptId).containsExactly(intento);
	}

	@Test
	void sin_ids_no_consulta_la_base() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		Statistics statistics = entityManagers.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		try {
			// El mínimo de tres: una tarea de fondo puede sumar consultas, no restarlas.
			long consultas = Long.MAX_VALUE;
			for (int i = 0; i < 3; i++) {
				long antes = statistics.getPrepareStatementCount();
				assertThat(buscar(curso, List.of())).isEmpty();
				consultas = Math.min(consultas, statistics.getPrepareStatementCount() - antes);
			}
			assertThat(consultas).isZero();
		} finally {
			statistics.setStatisticsEnabled(false);
		}
	}

	private UUID abierto(Desafios.Curso curso) {
		UUID desafio = publicado(curso, contenido, Map.of(), 80, 30);
		return id(Desafios.abrir(curso.alumno(), desafio).expectStatus().isCreated());
	}

	private List<AttemptView> buscar(Desafios.Curso curso, List<UUID> intentos) {
		return TenantScope.call(curso.escuela().id(), () -> directory.findAll(intentos));
	}
}
