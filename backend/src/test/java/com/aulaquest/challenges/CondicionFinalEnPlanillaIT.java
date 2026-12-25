package com.aulaquest.challenges;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.courses.domain.FinalStatus;
import com.aulaquest.courses.spi.FinalStatuses;
import com.aulaquest.courses.spi.StudentFinalStatus;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.challenges.Desafios.body;
import static com.aulaquest.challenges.Desafios.intentar;
import static com.aulaquest.challenges.Desafios.publicado;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** La condición final a la vista ({@code challenges-notas/spec.md}, criterio 22). */
@IntegrationTest
class CondicionFinalEnPlanillaIT {

	private static final String PLANILLA = Desafios.BASE + "/cohorts/{id}/grades";

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final DesafiosIT.Contenido contenido;
	private final FinalStatuses condiciones;

	@Autowired
	CondicionFinalEnPlanillaIT(TestOrganizations organizations, AccountService accounts, RestTestClient http,
			DesafiosIT.Contenido contenido, FinalStatuses condiciones) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.contenido = contenido;
		this.condiciones = condiciones;
	}

	@Test
	void la_planilla_y_la_fila_propia_muestran_la_condicion_cargada_de_cada_uno() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		Desafios.Cuenta otro = desafios.cuenta(curso.escuela(), Role.STUDENT, "Otro");
		UUID inscripcion = Desafios.validado(curso.docente(), otro.client(), curso.cohorte(), "O-1");
		cargar(curso, inscripcion, "PROMOTED");

		assertThat(filas(curso)).extracting(f -> f.get("accountId"), f -> f.get("finalStatus")).containsExactly(
				tuple(curso.alumnoId().toString(), null), tuple(otro.id().toString(), "PROMOTED"));
		assertThat(mia(otro.client(), curso)).containsEntry("finalStatus", "PROMOTED");
		assertThat(mia(curso.alumno(), curso)).containsEntry("finalStatus", null);
	}

	/** Criterio 22: corregir y anular avisan, y la condición no cambia. */
	@Test
	void corregir_y_anular_avisan_si_la_condicion_ya_esta_cargada_y_no_la_cambian() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID a = UUID.fromString((String) intentar(curso.alumno(), publicado(curso, contenido,
				Map.of("mandatory", true), 90)).get("id"));
		Map<String, Object> correccion = Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "score", 20, "reason", "x");

		assertThat(cambiar(curso, a, "corrections?preview=true", correccion)).containsEntry("finalStatusLoaded", false);
		cargar(curso, curso.inscripcion(), "REGULAR");
		assertThat(cambiar(curso, a, "corrections?preview=true", correccion)).containsEntry("finalStatusLoaded", true);
		assertThat(cambiar(curso, a, "corrections", correccion)).containsEntry("finalStatusLoaded", true);
		assertThat(cambiar(curso, a, "annulment",
				Map.of("id", UUID.randomUUID(), "expectedRevision", 1, "reason", "x")))
				.containsEntry("finalStatusLoaded", true);

		assertThat(filas(curso).getFirst()).containsEntry("finalStatus", "REGULAR");
	}

	/** Criterio 18 y n.º 797: el reintento no cambia nada de la nota ni de las monedas; solo el aviso. */
	@Test
	void el_reintento_da_la_misma_nota_y_monedas_y_el_aviso_de_ahora() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		UUID intento = UUID.fromString((String) intentar(curso.alumno(), publicado(curso, contenido,
				Map.of("mandatory", true, "coins", 100), 90)).get("id"));
		Map<String, Object> pedido = Map.of("id", UUID.randomUUID(), "expectedRevision", 0, "score", 20, "reason", "x");
		Map<String, Object> primera = cambiar(curso, intento, "corrections", pedido);
		Object cuenta = body(Desafios.cuentaPropia(curso.alumno(), curso.cohorte().id()).expectStatus().isOk());
		cargar(curso, curso.inscripcion(), "REGULAR");

		Map<String, Object> reintento = cambiar(curso, intento, "corrections", pedido);

		assertThat(primera).containsEntry("finalStatusLoaded", false).containsEntry("coinsMoved", -100.0);
		assertThat(reintento).containsEntry("finalStatusLoaded", true);
		Map<String, Object> sinAviso = new java.util.HashMap<>(reintento);
		sinAviso.put("finalStatusLoaded", false);
		assertThat(sinAviso).isEqualTo(primera);
		assertThat(body(Desafios.cuentaPropia(curso.alumno(), curso.cohorte().id()).expectStatus().isOk()))
				.isEqualTo(cuenta);
	}

	@Test
	void solo_responde_por_los_que_cursan_esa_cohorte_en_su_organizacion() {
		Desafios.Curso curso = Desafios.curso(organizations.create());
		cargar(curso, curso.inscripcion(), "DROPPED_OUT");
		List<UUID> alumno = List.of(curso.alumnoId());

		assertThat(TenantScope.call(curso.escuela().id(), () -> condiciones.of(curso.cohorte().id(), alumno)))
				.containsOnly(Map.entry(curso.alumnoId(), StudentFinalStatus.DROPPED_OUT));
		assertThat(TenantScope.call(organizations.create().id(), () -> condiciones.of(curso.cohorte().id(), alumno)))
				.isEmpty();
		assertThat(TenantScope.call(curso.escuela().id(), () -> condiciones.of(UUID.randomUUID(), alumno))).isEmpty();
		Desafios.retirar(curso.docente(), curso.inscripcion());
		assertThat(TenantScope.call(curso.escuela().id(), () -> condiciones.of(curso.cohorte().id(), alumno))).isEmpty();
		// Los nombres viajan de un enum al otro.
		assertThat(StudentFinalStatus.values()).extracting(Enum::name)
				.containsExactly(java.util.Arrays.stream(FinalStatus.values()).map(Enum::name).toArray(String[]::new));
	}

	private static void cargar(Desafios.Curso curso, UUID inscripcion, String condicion) {
		Desafios.put(curso.docente(), Desafios.COURSES + "/cohorts/{id}/final-statuses",
				Map.of("items", List.of(Map.of("enrollmentId", inscripcion, "status", condicion))), curso.cohorte().id())
				.expectStatus().isOk();
	}

	private static Map<String, Object> cambiar(Desafios.Curso curso, UUID intento, String que,
			Map<String, Object> pedido) {
		return body(Desafios.post(curso.docente(), Desafios.BASE + "/attempts/{id}/" + que, pedido, intento)
				.expectStatus().isOk());
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> filas(Desafios.Curso curso) {
		Map<String, Object> planilla = body(Desafios.get(curso.docente(), PLANILLA, curso.cohorte().id())
				.expectStatus().isOk());
		return (List<Map<String, Object>>) ((Map<String, Object>) planilla.get("students")).get("items");
	}

	private static Map<String, Object> mia(RestTestClient alumno, Desafios.Curso curso) {
		return body(Desafios.get(alumno, PLANILLA + "/me", curso.cohorte().id()).expectStatus().isOk());
	}
}
