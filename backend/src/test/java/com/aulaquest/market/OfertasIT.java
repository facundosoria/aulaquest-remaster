package com.aulaquest.market;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.market.Mercado.BASE;
import static com.aulaquest.market.Mercado.body;
import static com.aulaquest.market.Mercado.editar;
import static com.aulaquest.market.Mercado.escudo;
import static com.aulaquest.market.Mercado.get;
import static com.aulaquest.market.Mercado.id;
import static com.aulaquest.market.Mercado.items;
import static com.aulaquest.market.Mercado.list;
import static com.aulaquest.market.Mercado.oferta;
import static com.aulaquest.market.Mercado.ofertas;
import static com.aulaquest.market.Mercado.plantillas;
import static com.aulaquest.market.Mercado.problema;
import static com.aulaquest.market.Mercado.publicar;
import static org.assertj.core.api.Assertions.assertThat;

/** Las plantillas y las ofertas de la tienda de una cohorte: criterios 1 a 5 de la spec. */
@IntegrationTest
class OfertasIT {

	private static final String HANGUL = "한";

	private final TestOrganizations organizations;
	private final Mercado mercado;
	private final JdbcTemplate jdbc;

	@Autowired
	OfertasIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.mercado = new Mercado(accounts, http);
		this.jdbc = jdbc;
	}

	/** Criterio 1, sin la tienda (llega con la compra): el escudo copia el tipo y las 2 cargas de la plantilla. */
	@Test
	void el_docente_publica_un_escudo_con_los_valores_de_la_plantilla() {
		Mercado.Curso curso = Mercado.curso(organizations.create());

		Map<String, Object> oferta = body(publicar(curso.docente(), curso.cohorte().id(), "tpl-shield-base", 350, Map.of())
				.expectStatus().isCreated());

		assertThat(oferta).containsEntry("itemType", "SHIELD").containsEntry("templateKey", "tpl-shield-base")
				.containsEntry("uses", 2).containsEntry("challengeScope", "PRACTICAL_ONLY")
				.containsEntry("usableInExams", true).containsEntry("price", 350).containsEntry("active", true)
				.containsEntry("unitsSold", 0).containsEntry("cohortId", curso.cohorte().id().toString());
		assertThat(oferta.get("totalStock")).isNull();
		assertThat(oferta.get("livesGranted")).isNull();
		assertThat(oferta.get("multiplier")).isNull();
		UUID ofertaId = UUID.fromString((String) oferta.get("id"));
		assertThat(items(ofertas(curso.docente(), curso.cohorte().id()).expectStatus().isOk()))
				.extracting(o -> o.get("id")).containsExactly(ofertaId.toString());
		assertThat(body(oferta(curso.docente(), curso.cohorte().id(), ofertaId).expectStatus().isOk()))
				.containsEntry("name", oferta.get("name"));
	}

	/** Criterio 2: cada límite, de un lado y del otro del borde. */
	@Test
	void los_limites_de_la_oferta_en_el_borde() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();

		invalida(publicar(docente, cohorte, "tpl-shield-base", 350, Map.of("name", "a".repeat(51))));
		invalida(publicar(docente, cohorte, "tpl-shield-base", 0, Map.of()));
		invalida(publicar(docente, cohorte, "tpl-shield-base", 1_000_000, Map.of()));
		invalida(publicar(docente, cohorte, "tpl-shield-base", 350, Map.of("totalStock", 501)));
		invalida(publicar(docente, cohorte, "tpl-boost-xp", 400, Map.of("multiplier", 1.09)));
		invalida(publicar(docente, cohorte, "tpl-boost-xp", 400, Map.of("multiplier", 10.01)));
		invalida(publicar(docente, cohorte, "tpl-boost-coins", 300, Map.of("durationMinutes", 60, "uses", 2)));
		invalida(publicar(docente, cohorte, "tpl-shield-base", 350, Map.of("livesGranted", 1)));
		invalida(publicar(docente, cohorte, "tpl-no-existe", 350, Map.of()));
		invalida(publicar(docente, cohorte, "tpl-shield-base", 350,
				Map.of("expiresAt", Instant.now().minus(1, ChronoUnit.MINUTES).toString())));
		invalida(publicar(docente, cohorte, "tpl-shield-base", 350, Map.of("description", "a".repeat(501))));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM market_offer WHERE cohort_id = ?", Integer.class, cohorte))
				.isZero();

		// En el máximo, también con caracteres de más de un byte: la columna alcanza.
		assertThat(body(publicar(docente, cohorte, "tpl-shield-base", 999_999, Map.of("name", "a".repeat(50),
				"totalStock", 500)).expectStatus().isCreated())).containsEntry("totalStock", 500)
				.containsEntry("availableStock", 500).containsEntry("price", 999_999);
		Map<String, Object> hangul = body(publicar(docente, cohorte, "tpl-shield-base", 1, Map.of("name", HANGUL.repeat(50),
				"description", HANGUL.repeat(500))).expectStatus().isCreated());
		assertThat(hangul).containsEntry("name", HANGUL.repeat(50)).containsEntry("description", HANGUL.repeat(500));
		assertThat(body(publicar(docente, cohorte, "tpl-boost-xp", 400, Map.of("multiplier", 10.00))
				.expectStatus().isCreated()).get("multiplier")).isEqualTo(10.0);
		Map<String, Object> porEvaluaciones = body(publicar(docente, cohorte, "tpl-boost-xp", 400,
				Map.of("multiplier", 1.10, "uses", 3)).expectStatus().isCreated());
		assertThat(porEvaluaciones).containsEntry("uses", 3).containsEntry("multiplier", 1.1);
		assertThat(porEvaluaciones.get("durationMinutes")).isNull();
	}

	/** Criterio 3: publicar y editar piden papel de escritura; el de solo lectura ve la lista; el administrador publica sin papel. */
	@Test
	void publican_y_editan_solo_el_papel_de_escritura_y_el_administrador() {
		TestOrganization escuela = organizations.create();
		Mercado.Curso curso = Mercado.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		UUID oferta = escudo(curso, 350, 10);
		Mercado.Cuenta soloLectura = mercado.cuenta(escuela, Role.PROFESSOR, "Lectura");
		Mercado.asignar(curso.docente(), curso.cohorte(), soloLectura.id(), "PROFESSOR_READ_ONLY");
		Mercado.Cuenta sinPapel = mercado.cuenta(escuela, Role.PROFESSOR, "Ajeno");
		Mercado.Cuenta gestorSinPapel = mercado.cuenta(escuela, Role.GESTOR, "Gestor");

		for (RestTestClient sinPermiso : List.of(soloLectura.client(), sinPapel.client(), gestorSinPapel.client(),
				curso.alumno())) {
			problema(publicar(sinPermiso, cohorte, "tpl-shield-base", 350, Map.of()), 403, "forbidden");
			problema(editar(sinPermiso, cohorte, oferta, Map.of("price", 1)), 403, "forbidden");
		}
		assertThat(items(ofertas(soloLectura.client(), cohorte).expectStatus().isOk())).hasSize(1);
		problema(ofertas(sinPapel.client(), cohorte), 403, "forbidden");
		problema(ofertas(curso.alumno(), cohorte), 403, "forbidden");

		publicar(escuela.as(Role.ADMIN), cohorte, "tpl-life-potion", 500, Map.of()).expectStatus().isCreated();
		editar(escuela.as(Role.ADMIN), cohorte, oferta, Map.of("price", 300)).expectStatus().isOk();
		Mercado.Cuenta gestor = mercado.cuenta(escuela, Role.GESTOR, "ConPapel");
		Mercado.asignar(curso.docente(), curso.cohorte(), gestor.id(), "GESTOR");
		editar(gestor.client(), cohorte, oferta, Map.of("price", 320)).expectStatus().isOk();
		assertThat(Mercado.stock(jdbc, oferta)).containsEntry("total_stock", 10);
		assertThat(jdbc.queryForObject("SELECT price FROM market_offer WHERE id = ?", Integer.class, oferta)).isEqualTo(320);
	}

	/** Criterio 4: con 10 de stock y 3 vendidas, el total en 2 es 400 y en 5 deja 2 disponibles. */
	@Test
	void el_stock_no_queda_por_debajo_de_lo_vendido() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID oferta = escudo(curso, 350, 10);
		// Tres ventas, escritas como las deja la compra.
		jdbc.update("UPDATE market_offer SET available_stock = 7, units_sold = 3 WHERE id = ?", oferta);

		invalida(editar(curso.docente(), cohorte, oferta, Map.of("totalStock", 2)));
		assertThat(Mercado.stock(jdbc, oferta)).containsEntry("total_stock", 10).containsEntry("available_stock", 7);

		assertThat(body(editar(curso.docente(), cohorte, oferta, Map.of("totalStock", 5)).expectStatus().isOk()))
				.containsEntry("totalStock", 5).containsEntry("availableStock", 2).containsEntry("unitsSold", 3);
	}

	/** Criterio 5. */
	@Test
	void el_alumno_no_ve_las_plantillas_y_el_docente_ve_las_cuatro() {
		Mercado.Curso curso = Mercado.curso(organizations.create());

		problema(plantillas(curso.alumno()), 403, "forbidden");
		List<Map<String, Object>> plantillas = list(plantillas(curso.docente()).expectStatus().isOk());
		assertThat(plantillas).extracting(p -> p.get("key")).containsExactly("tpl-boost-coins", "tpl-boost-xp",
				"tpl-life-potion", "tpl-shield-base");
		assertThat(plantillas.getFirst()).containsEntry("itemType", "BOOST_COINS").containsEntry("defaultPrice", 300);
		@SuppressWarnings("unchecked")
		Map<String, Object> monedas = (Map<String, Object>) plantillas.getFirst().get("defaults");
		assertThat(monedas).containsEntry("uses", 3).containsEntry("multiplier", 2.0)
				.containsEntry("consumptionRule", "CONSUME_ON_PASS_ONLY");
	}

	@Test
	void editar_cambia_solo_lo_que_viene_y_desactivar_la_saca_del_filtro_de_activas() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID oferta = id(publicar(curso.docente(), cohorte, "tpl-boost-coins", 300, Map.of("description", "Algo"))
				.expectStatus().isCreated());

		Map<String, Object> editada = body(editar(curso.docente(), cohorte, oferta, Map.of("name", "  Imán  ",
				"active", false, "durationMinutes", 90)).expectStatus().isOk());

		assertThat(editada).containsEntry("name", "Imán").containsEntry("active", false).containsEntry("price", 300)
				.containsEntry("description", "Algo").containsEntry("durationMinutes", 90)
				.containsEntry("multiplier", 2.0).containsEntry("itemType", "BOOST_COINS");
		assertThat(editada.get("uses")).isNull();
		assertThat(items(get(curso.docente(), BASE + "/cohorts/{c}/offers?active=true", cohorte))).isEmpty();
		assertThat(items(get(curso.docente(), BASE + "/cohorts/{c}/offers?active=false", cohorte))).hasSize(1);
		// La plantilla y el tipo no cambian; un campo que no es del tipo, tampoco entra.
		invalida(editar(curso.docente(), cohorte, oferta, Map.of("templateKey", "tpl-shield-base")));
		invalida(editar(curso.docente(), cohorte, oferta, Map.of("livesGranted", 2)));
		invalida(editar(curso.docente(), cohorte, oferta, Map.of("uses", 2, "durationMinutes", 30)));
		// Una descripción vacía la borra.
		assertThat(body(editar(curso.docente(), cohorte, oferta, Map.of("description", "")).expectStatus().isOk())
				.get("description")).isNull();
	}

	@Test
	void una_oferta_de_otra_cohorte_no_existe_en_esta() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID oferta = escudo(curso, 350, null);
		Mercado.Cohorte otra = Mercado.cohorteActiva(curso.docente());

		problema(oferta(curso.docente(), otra.id(), oferta), 404, "not-found");
		problema(editar(curso.docente(), otra.id(), oferta, Map.of("price", 1)), 404, "not-found");
		problema(ofertas(curso.docente(), UUID.randomUUID()), 404, "not-found");
	}

	/** El estado de la cohorte se le pregunta a courses al publicar y al editar: archivada, la tienda no cambia. */
	@Test
	void en_una_cohorte_archivada_no_se_publica_ni_se_edita_pero_se_ven_las_ofertas() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID oferta = escudo(curso, 350, 10);
		Mercado.archivar(curso.docente(), curso.cohorte(), curso.inscripcion());

		problema(publicar(curso.docente(), cohorte, "tpl-shield-base", 350, Map.of()), 409, "conflict");
		problema(editar(curso.docente(), cohorte, oferta, Map.of("active", false)), 409, "conflict");
		assertThat(items(ofertas(curso.docente(), cohorte).expectStatus().isOk())).singleElement()
				.satisfies(o -> assertThat(o).containsEntry("active", true));
	}

	/**
	 * Precio entero, como el viejo ({@code CatalogOfferPublishDto.java:98}, {@code StrictCoinPriceDeserializer}):
	 * {@code 349.99} es 400 y no publica 349. Lo mismo el stock, las cargas y las vidas, al publicar y al editar.
	 * La regla es de {@code platform} para toda la app ({@code EnterosEstrictosIT}).
	 */
	@Test
	void un_entero_con_decimales_es_400_y_no_se_trunca() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		RestTestClient docente = curso.docente();
		UUID cohorte = curso.cohorte().id();

		invalida(publicar(docente, cohorte, "tpl-shield-base", 350, Map.of("price", 349.99)));
		invalida(publicar(docente, cohorte, "tpl-shield-base", 350, Map.of("totalStock", 10.9)));
		invalida(publicar(docente, cohorte, "tpl-shield-base", 350, Map.of("uses", 2.7)));
		invalida(publicar(docente, cohorte, "tpl-life-potion", 350, Map.of("livesGranted", 1.9)));
		invalida(publicar(docente, cohorte, "tpl-shield-base", 350, Map.of("price", "350")));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM market_offer WHERE cohort_id = ?", Integer.class, cohorte))
				.isZero();

		UUID oferta = escudo(curso, 350, 10);
		invalida(editar(docente, cohorte, oferta, Map.of("price", 349.99)));
		invalida(editar(docente, cohorte, oferta, Map.of("totalStock", 10.9)));
		assertThat(body(Mercado.oferta(docente, cohorte, oferta).expectStatus().isOk())).containsEntry("price", 350)
				.containsEntry("totalStock", 10);
	}

	private static void invalida(RestTestClient.ResponseSpec response) {
		problema(response, 400, "validation-error");
	}
}
