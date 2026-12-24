package com.aulaquest.grading.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Clock;
import java.util.UUID;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.aulaquest.grading.Cola;
import com.aulaquest.grading.Trabajador;
import com.aulaquest.grading.application.SourcesDirectory;
import com.aulaquest.grading.application.WorkerService;
import com.aulaquest.grading.application.WorkerSettings;
import com.aulaquest.grading.domain.port.Jobs;
import com.aulaquest.grading.domain.port.QueueEntries;
import com.aulaquest.grading.domain.port.RowLocks;
import com.aulaquest.grading.spi.GradingQueue;
import com.aulaquest.grading.spi.GradingTicket;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code grading-confianza}, criterio 4, la parte del monolito: con la versión mínima del contrato en 2. Los tests
 * corren con 1 y la configuración es una sola, así que acá se arman el servicio y su controller con 2, sobre la base de
 * siempre.
 */
@IntegrationTest
class VersionMinimaDelWorkerIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;
	private final Cola cola;
	private final MockMvc conMinimoDos;
	private final Logger registro = (Logger) LoggerFactory.getLogger(WorkerService.class);
	private final ListAppender<ILoggingEvent> avisos = new ListAppender<>();

	@Autowired
	VersionMinimaDelWorkerIT(TestOrganizations organizations, JdbcTemplate jdbc, GradingQueue queue, Jobs jobs,
			QueueEntries entries, RowLocks locks, SourcesDirectory sources, ApplicationEventPublisher events,
			PlatformTransactionManager transactions, Clock clock, JsonMapper json) {
		this.organizations = organizations;
		this.jdbc = jdbc;
		this.cola = new Cola(queue, new TransactionTemplate(transactions));
		WorkerService servicio = new WorkerService(jobs, entries, locks, sources, events, transactions, clock,
				new WorkerSettings(Trabajador.CREDENCIAL, 2));
		this.conMinimoDos = MockMvcBuilders.standaloneSetup(new WorkerController(servicio, json)).build();
	}

	@BeforeEach
	void preparar() {
		Cola.vaciar(jdbc);
		avisos.start();
		registro.addAppender(avisos);
	}

	@AfterEach
	void limpiar() {
		registro.detachAppender(avisos);
		Cola.vaciar(jdbc);
	}

	@Test
	void un_worker_anterior_recibe_204_no_gasta_la_entrega_y_queda_avisado() throws Exception {
		TestOrganization escuela = organizations.create();
		GradingTicket ticket = cola.encolar(escuela.id(), Cola.pedido("entrega-1", UUID.randomUUID()));

		MockHttpServletResponse respuesta = pedir("{\"workerId\":\"worker-viejo\",\"profiles\":[\"java21-junit\"]}");

		assertThat(respuesta.getStatus()).isEqualTo(204);
		assertThat(jdbc.queryForMap("SELECT status, attempts FROM grading_job WHERE id = ?", ticket.jobId()))
				.containsEntry("status", "QUEUED").containsEntry("attempts", 0);
		assertThat(avisos.list).singleElement().satisfies(aviso -> {
			assertThat(aviso.getLevel()).isEqualTo(Level.WARN);
			assertThat(aviso.getFormattedMessage()).contains("worker-viejo", "versión 1", "la 2");
		});

		// El mismo worker vuelve a preguntar: 204 otra vez, sin otro aviso.
		assertThat(pedir("{\"workerId\":\"worker-viejo\",\"profiles\":[\"java21-junit\"]}").getStatus()).isEqualTo(204);
		assertThat(avisos.list).hasSize(1);

		MockHttpServletResponse nuevo =
				pedir("{\"workerId\":\"worker-nuevo\",\"profiles\":[\"java21-junit\"],\"contract\":2}");
		assertThat(nuevo.getStatus()).isEqualTo(200);
		assertThat(nuevo.getContentAsString()).contains(ticket.jobId().toString(), "\"contract\":2");
		assertThat(avisos.list).hasSize(1);
	}

	@Test
	void cambiar_de_nombre_no_saltea_el_freno() throws Exception {
		for (int i = 0; i < 30; i++) {
			assertThat(pedir("{\"workerId\":\"w" + i + "\",\"profiles\":[\"java21-junit\"]}").getStatus()).isEqualTo(204);
		}

		assertThat(avisos.list).hasSize(21);
		assertThat(avisos.list.getLast().getFormattedMessage()).startsWith("Hay más workers");
	}

	private MockHttpServletResponse pedir(String cuerpo) throws Exception {
		return conMinimoDos.perform(post(WorkerController.PREFIX + "/claims")
				.contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andReturn().getResponse();
	}
}
