package com.aulaquest.market;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.market.Mercado.BASE;
import static com.aulaquest.market.Mercado.body;
import static com.aulaquest.market.Mercado.comprar;
import static com.aulaquest.market.Mercado.compras;
import static com.aulaquest.market.Mercado.cuenta;
import static com.aulaquest.market.Mercado.dar;
import static com.aulaquest.market.Mercado.editar;
import static com.aulaquest.market.Mercado.escudo;
import static com.aulaquest.market.Mercado.get;
import static com.aulaquest.market.Mercado.items;
import static com.aulaquest.market.Mercado.oferta;
import static com.aulaquest.market.Mercado.problema;
import static com.aulaquest.market.Mercado.publicar;
import static com.aulaquest.market.Mercado.stock;
import static com.aulaquest.market.Mercado.tienda;
import static org.assertj.core.api.Assertions.assertThat;

/** Los tipos que todavía no tienen efecto no se venden, con la lista de producción: criterios 16 a 19. */
@IntegrationTest
class SinEfectoIT {

	private final TestOrganizations organizations;
	private final Mercado mercado;
	private final JdbcTemplate jdbc;
	private final SellableTestBeans.Lista lista;

	@Autowired
	SinEfectoIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			SellableTestBeans.Lista lista) {
		this.organizations = organizations;
		this.mercado = new Mercado(accounts, http);
		this.jdbc = jdbc;
		this.lista = lista;
	}

	@Test
	void solo_se_publica_la_pocion() {
		Mercado.Curso curso = cursoConLaListaDeProduccion();
		UUID cohorte = curso.cohorte().id();

		for (String plantilla : List.of("tpl-shield-base", "tpl-boost-xp", "tpl-boost-coins")) {
			sinEfecto(publicar(curso.docente(), cohorte, plantilla, 100, Map.of()), "conflict");
			sinEfecto(publicar(curso.docente(), cohorte, plantilla, 100, Map.of("active", false)), "conflict");
		}
		publicar(curso.docente(), cohorte, "tpl-life-potion", 100, Map.of()).expectStatus().isCreated()
				.expectBody().jsonPath("$.sellable").isEqualTo(true);
		assertThat(Mercado.list(Mercado.plantillas(curso.docente()).expectStatus().isOk()))
				.allSatisfy(t -> assertThat(t.get("sellable")).isEqualTo("LIFE".equals(t.get("itemType"))));
	}

	@Test
	void una_oferta_vieja_solo_se_puede_desactivar_y_no_sale_en_la_tienda_ni_se_compra() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 500);
		UUID vieja = escudo(curso, 100, 5);
		lista.usarLaDeProduccion(curso.escuela().id());

		assertThat(body(oferta(curso.docente(), cohorte, vieja).expectStatus().isOk())).containsEntry("sellable", false)
				.containsEntry("active", true);
		assertThat(items(tienda(curso.alumno(), cohorte).expectStatus().isOk())).isEmpty();
		problema(get(curso.alumno(), BASE + "/cohorts/{c}/store/{o}", cohorte, vieja), 404, "not-found");
		sinEfecto(comprar(curso.alumno(), cohorte, vieja, "k1"), "offer-unavailable");
		assertThat(compras(jdbc, curso.alumnoId())).isZero();
		assertThat(cuenta(jdbc, cohorte, curso.alumnoId()).get("balance").toString()).startsWith("500");
		assertThat(stock(jdbc, vieja)).containsEntry("available_stock", 5).containsEntry("units_sold", 0);

		sinEfecto(editar(curso.docente(), cohorte, vieja, Map.of("price", 90)), "conflict");
		editar(curso.docente(), cohorte, vieja, Map.of("active", false)).expectStatus().isOk();
		sinEfecto(editar(curso.docente(), cohorte, vieja, Map.of("active", true)), "conflict");
		assertThat(body(oferta(curso.docente(), cohorte, vieja).expectStatus().isOk())).containsEntry("active", false)
				.containsEntry("price", 100);
	}

	@Test
	void lo_ya_comprado_queda_y_repetir_el_pedido_devuelve_la_misma_compra() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 500);
		UUID vieja = escudo(curso, 100, 5);
		Object compra = body(comprar(curso.alumno(), cohorte, vieja, "k1").expectStatus().isCreated()).get("id");
		lista.usarLaDeProduccion(curso.escuela().id());

		assertThat(body(comprar(curso.alumno(), cohorte, vieja, "k1").expectStatus().isOk()).get("id")).isEqualTo(compra);
		assertThat(items(Mercado.compras(curso.alumno()).expectStatus().isOk())).singleElement()
				.satisfies(o -> assertThat(o.get("id")).isEqualTo(compra));
		assertThat(items(get(curso.alumno(), "/api/v1/economy/cohorts/{c}/accounts/me/items", cohorte)
				.expectStatus().isOk())).singleElement().satisfies(i -> assertThat(i).containsEntry("itemType", "SHIELD")
						.containsEntry("status", "AVAILABLE"));
		assertThat(cuenta(jdbc, cohorte, curso.alumnoId()).get("balance").toString()).startsWith("400");
	}

	private Mercado.Curso cursoConLaListaDeProduccion() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		lista.usarLaDeProduccion(curso.escuela().id());
		return curso;
	}

	private static void sinEfecto(RestTestClient.ResponseSpec response, String tipo) {
		response.expectStatus().isEqualTo(409).expectBody().jsonPath("$.type").isEqualTo(Mercado.PROBLEM + tipo)
				.jsonPath("$.reason").isEqualTo("NO_EFFECT_YET");
	}
}
