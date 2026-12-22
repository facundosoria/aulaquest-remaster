package com.aulaquest.roadmap;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.Desafios;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Lo que repiten los tests de integración de {@code roadmap}: los pedidos a {@code /api/v1/roadmap} y las reglas
 * armadas a mano. La cohorte, los alumnos y los desafíos salen de {@link Desafios}. No es un bean.
 */
final class Camino {

	static final String BASE = "/api/v1/roadmap";

	private Camino() {
	}

	static RestTestClient.ResponseSpec ver(RestTestClient client, UUID cohortId) {
		return Desafios.get(client, BASE + "/cohorts/{cohortId}/roadmap", cohortId);
	}

	static RestTestClient.ResponseSpec crearSeccion(RestTestClient client, UUID cohortId, Map<String, Object> datos) {
		return Desafios.post(client, BASE + "/cohorts/{cohortId}/roadmap/sections", seccion(datos), cohortId);
	}

	/** Una sección con ese nombre, al final; devuelve su id. */
	static UUID seccion(RestTestClient client, UUID cohortId, String nombre) {
		return Desafios.id(crearSeccion(client, cohortId, Map.of("name", nombre)).expectStatus().isCreated());
	}

	static RestTestClient.ResponseSpec reemplazarSeccion(RestTestClient client, UUID sectionId, Map<String, Object> datos) {
		return Desafios.put(client, BASE + "/sections/{id}", seccion(datos), sectionId);
	}

	static RestTestClient.ResponseSpec borrarSeccion(RestTestClient client, UUID sectionId) {
		return client.delete().uri(BASE + "/sections/{id}", sectionId).exchange();
	}

	static RestTestClient.ResponseSpec crearNodo(RestTestClient client, UUID sectionId, Map<String, Object> datos) {
		return Desafios.post(client, BASE + "/sections/{id}/nodes", nodo(datos), sectionId);
	}

	/** Un nodo de desafío con ese desafío; devuelve su id. */
	static UUID nodoDeDesafio(RestTestClient client, UUID sectionId, UUID challengeId) {
		return Desafios.id(crearNodo(client, sectionId, Map.of("type", "CHALLENGE", "challengeId", challengeId))
				.expectStatus().isCreated());
	}

	static RestTestClient.ResponseSpec reemplazarNodo(RestTestClient client, UUID nodeId, Map<String, Object> datos) {
		Map<String, Object> pedido = new HashMap<>(nodo(datos));
		if (!datos.containsKey("type")) {
			pedido.remove("type");
		}
		return Desafios.put(client, BASE + "/nodes/{id}", pedido, nodeId);
	}

	static RestTestClient.ResponseSpec borrarNodo(RestTestClient client, UUID nodeId) {
		return client.delete().uri(BASE + "/nodes/{id}", nodeId).exchange();
	}

	/** El camino de quien pide, con su estado. */
	static RestTestClient.ResponseSpec mio(RestTestClient client, UUID cohortId) {
		return Desafios.get(client, BASE + "/cohorts/{cohortId}/roadmap/me", cohortId);
	}

	/** El camino de un alumno, para el personal. */
	static RestTestClient.ResponseSpec deAlumno(RestTestClient client, UUID cohortId, UUID studentId) {
		return Desafios.get(client, BASE + "/cohorts/{cohortId}/roadmap/students/{studentId}", cohortId, studentId);
	}

	/** Las secciones de un camino con estado, por id. */
	@SuppressWarnings("unchecked")
	static Map<String, Map<String, Object>> secciones(Map<String, Object> camino) {
		Map<String, Map<String, Object>> porId = new HashMap<>();
		((List<Map<String, Object>>) camino.get("sections")).forEach(s -> porId.put((String) s.get("id"), s));
		return porId;
	}

	/** Los nodos de un camino con estado, de todas las secciones, por id. */
	@SuppressWarnings("unchecked")
	static Map<String, Map<String, Object>> nodos(Map<String, Object> camino) {
		Map<String, Map<String, Object>> porId = new HashMap<>();
		((List<Map<String, Object>>) camino.get("sections")).forEach(s -> ((List<Map<String, Object>>) s.get("nodes"))
				.forEach(n -> porId.put((String) n.get("id"), n)));
		return porId;
	}

	/** Un pedido de sección: nombre "Sección" y posición 0 si no vienen. */
	static Map<String, Object> seccion(Map<String, Object> datos) {
		Map<String, Object> pedido = new HashMap<>();
		pedido.put("name", "Sección");
		pedido.put("position", 0);
		pedido.putAll(datos);
		return pedido;
	}

	/** Un pedido de nodo: de contenido con título "Nodo" y posición 0 si no vienen. */
	static Map<String, Object> nodo(Map<String, Object> datos) {
		Map<String, Object> pedido = new HashMap<>();
		pedido.put("type", "CONTENT");
		pedido.put("title", "Nodo");
		pedido.put("position", 0);
		pedido.putAll(datos);
		return pedido;
	}

	// --- Reglas ---

	static Map<String, Object> y(Object... operandos) {
		return Map.of("op", "AND", "operands", List.of(operandos));
	}

	static Map<String, Object> o(Object... operandos) {
		return Map.of("op", "OR", "operands", List.of(operandos));
	}

	static Map<String, Object> conXp(long minXp, Object... operandos) {
		return Map.of("op", "AND", "minXp", minXp, "operands", List.of(operandos));
	}

	static Map<String, Object> nodo(UUID id) {
		return Map.of("node", id.toString());
	}

	static Map<String, Object> seccionHoja(UUID id) {
		return Map.of("section", id.toString());
	}

	// --- Directo en la base, para los topes ---

	/** El id del camino de la cohorte. */
	static UUID camino(JdbcTemplate jdbc, UUID cohortId) {
		return jdbc.queryForObject("select id from roadmap_roadmap where cohort_id = ?", UUID.class, cohortId);
	}

	/**
	 * {@code cantidad} nodos de desafío en la sección, escritos en la base sin pasar por la API (con desafíos que
	 * {@code challenges} no conoce): para llegar a los topes sin quinientos pedidos.
	 */
	static List<UUID> nodosEnLaBase(JdbcTemplate jdbc, UUID organizationId, UUID roadmapId, UUID sectionId, int cantidad) {
		List<Object[]> filas = new ArrayList<>();
		List<UUID> ids = new ArrayList<>();
		Instant ahora = Instant.now();
		for (int i = 0; i < cantidad; i++) {
			UUID id = UUID.randomUUID();
			ids.add(id);
			filas.add(new Object[] { id, organizationId, roadmapId, sectionId, "Nodo " + i, UUID.randomUUID(),
					java.sql.Timestamp.from(ahora) });
		}
		jdbc.batchUpdate("insert into roadmap_node (id, organization_id, roadmap_id, section_id, type, title, challenge_id,"
				+ " lives_policy, position, created_at, updated_at) values (?, ?, ?, ?, 'CHALLENGE', ?, ?, 'STANDARD', 0, ?, ?)",
				filas.stream().map(fila -> new Object[] { fila[0], fila[1], fila[2], fila[3], fila[4], fila[5], fila[6],
						fila[6] }).toList());
		return ids;
	}

	/** {@code cantidad} secciones en la base, sin pasar por la API. */
	static void seccionesEnLaBase(JdbcTemplate jdbc, UUID organizationId, UUID roadmapId, int cantidad) {
		List<Object[]> filas = new ArrayList<>();
		java.sql.Timestamp ahora = java.sql.Timestamp.from(Instant.now());
		for (int i = 0; i < cantidad; i++) {
			filas.add(new Object[] { UUID.randomUUID(), organizationId, roadmapId, "Sección " + i, ahora, ahora });
		}
		jdbc.batchUpdate("insert into roadmap_section (id, organization_id, roadmap_id, name, position, created_at,"
				+ " updated_at) values (?, ?, ?, ?, 0, ?, ?)", filas);
	}
}
