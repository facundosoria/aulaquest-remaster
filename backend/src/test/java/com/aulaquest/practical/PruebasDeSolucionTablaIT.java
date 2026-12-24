package com.aulaquest.practical;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.practical.domain.PracticalContent;
import com.aulaquest.practical.domain.ReferenceRun;
import com.aulaquest.practical.domain.port.Contents;
import com.aulaquest.practical.domain.port.ReferenceRuns;
import com.aulaquest.practical.domain.rules.ContentRules;
import com.aulaquest.practical.domain.rules.ContentRules.CheckedContent;
import com.aulaquest.practical.domain.rules.ContentRules.ContentInput;
import com.aulaquest.practical.domain.rules.ContentRules.SuiteInput;
import com.aulaquest.practical.domain.rules.ContentVersion;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La tabla de pruebas de la solución: sus restricciones. */
@IntegrationTest
class PruebasDeSolucionTablaIT {

	private static final Instant AHORA = Instant.parse("2026-12-23T12:00:00Z");
	private static final ContentVersion VERSION = new ContentVersion("a".repeat(40), "b".repeat(40), "c".repeat(64));

	@Autowired
	private TestOrganizations organizations;
	@Autowired
	private Contents contents;
	@Autowired
	private ReferenceRuns runs;
	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void una_sola_en_cola_por_desafio_y_organizacion_y_solo_con_contenido() {
		UUID a = organizations.create().id();
		UUID b = organizations.create().id();
		UUID desafio = UUID.randomUUID();

		for (UUID organizacion : List.of(a, b)) {
			TenantScope.run(organizacion, () -> {
				contenido(desafio);
				assertThatCode(() -> runs.saveAndFlush(control(desafio, null, AHORA))).doesNotThrowAnyException();
			});
		}
		TenantScope.run(a, () -> {
			assertThatThrownBy(() -> runs.saveAndFlush(control(desafio, null, AHORA)))
					.isInstanceOf(DataIntegrityViolationException.class)
					.hasMessageContaining(ReferenceRun.QUEUED_CONSTRAINT);
			assertThatThrownBy(() -> runs.saveAndFlush(control(UUID.randomUUID(), null, AHORA)))
					.isInstanceOf(DataIntegrityViolationException.class)
					.hasMessageContaining("practical_reference_run_content_fkey");
		});
	}

	/** Cada restricción, contra una fila válida a la que se le cambia una cosa: la base la rechaza aunque el código no. */
	@Test
	void la_tabla_rechaza_lo_que_la_prueba_no_puede_ser() {
		TenantScope.run(organizations.create().id(), () -> {
			UUID control = runs.saveAndFlush(control(contenido(UUID.randomUUID()), null, AHORA)).id();
			UUID publicar = runs.saveAndFlush(ReferenceRun.publish(contenido(UUID.randomUUID()), VERSION,
					UUID.randomUUID(), AHORA)).id();

			rechazado("round", control, "round = 3");
			rechazado("round", publicar, "round = 4");
			rechazado("job_count", control, "job_count = 4");
			rechazado("requested", publicar, "requested_by = NULL");
			rechazado("outcome", control, "outcome = 'OTRO', run_key = request_key, run_started_at = now(), "
					+ "run_finished_at = now()");
			rechazado("size", control, "suites = to_jsonb(repeat('x', 65535))");
			rechazado("size", control, "suite_counts = to_jsonb(repeat('x', 65535))");
			rechazado("times", control, corrida("COMPLETED") + ", run_finished_at = now() - interval '1 second'");
			rechazado("run", control, "outcome = 'COMPLETED'");
			rechazado("run", control, "run_key = request_key");
			rechazado("finished", control, "finished_at = now()");
			rechazado("finished", control, "status = 'SUPERSEDED'");
			rechazado("finished", control, "status = 'SUPERSEDED', finished_at = now()");
			rechazado("reason", control, "reason = 'ALGO'");
			rechazado("reason", control, "status = 'FAILED', finished_at = now(), next_job_at = NULL");
			// Sin haber corrido, o con la corrida de otra vuelta, no hay veredicto.
			String desaprobada = ", status = 'NOT_PASSED', reason = 'X', finished_at = now(), next_job_at = NULL";
			rechazado("verdict", control, desaprobada.substring(2));
			rechazado("verdict", control, corrida("COMPLETED") + ", run_key = 'ref:otra'" + desaprobada);
			String aprobada = ", status = 'PASSED', finished_at = now(), next_job_at = NULL, image = 'sha256:a', "
					+ "suite_counts = '[]'";
			rechazado("passed", control, corrida("TIMEOUT") + aprobada);
			rechazado("passed", publicar, corrida("COMPLETED") + aprobada);
			rechazado("passed", control, corrida("COMPLETED") + aprobada.replace("'sha256:a'", "NULL"));
			// La fila sirve: con todo en orden, aprueba.
			assertThat(cambiar(control, corrida("COMPLETED") + aprobada)).isEqualTo(1);
			assertThat(cambiar(publicar, "round = 2, " + corrida("COMPLETED") + aprobada)).isEqualTo(1);
		});
	}

	@Test
	void dos_pruebas_no_comparten_la_clave_de_un_trabajo() {
		TenantScope.run(organizations.create().id(), () -> {
			ReferenceRun primera = runs.saveAndFlush(control(contenido(UUID.randomUUID()), null, AHORA));
			UUID segunda = runs.saveAndFlush(control(contenido(UUID.randomUUID()), null, AHORA)).id();

			assertThatThrownBy(() -> cambiar(segunda, "request_key = '" + primera.requestKey() + "'"))
					.hasMessageContaining("practical_reference_run_request_key");
		});
	}

	private static String corrida(String outcome) {
		return "outcome = '" + outcome + "', run_key = request_key, run_started_at = now(), run_finished_at = now()";
	}

	/** Las asignaciones repetidas no valen en SQL: la última pisa a la anterior. */
	private int cambiar(UUID id, String cambio) {
		Map<String, String> columnas = new LinkedHashMap<>();
		for (String parte : cambio.split(", (?=[a-z_]+ = )")) {
			columnas.put(parte.substring(0, parte.indexOf(' ')), parte);
		}
		return jdbc.update("UPDATE practical_reference_run SET " + String.join(", ", columnas.values()) + " WHERE id = ?",
				id);
	}

	private void rechazado(String restriccion, UUID id, String cambio) {
		assertThatThrownBy(() -> cambiar(id, cambio)).as(cambio)
				.hasMessageContaining("practical_reference_run_" + restriccion + "_check");
	}

	private static ReferenceRun control(UUID desafio, UUID quien, Instant cuando) {
		return ReferenceRun.control(desafio, VERSION, quien, cuando, cuando);
	}

	private UUID contenido(UUID desafio) {
		CheckedContent contenido = ContentRules.check(new ContentInput("escuela/plantilla", "java21-junit", null, null,
				List.of(new SuiteInput("basicos", List.of("MainTest"), 10, 100))), "escuela");
		contents.saveAndFlush(new PracticalContent(desafio, contenido, UUID.randomUUID(), AHORA));
		return desafio;
	}
}
