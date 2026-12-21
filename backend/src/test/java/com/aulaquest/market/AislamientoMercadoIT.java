package com.aulaquest.market;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.market.Mercado.BASE;
import static com.aulaquest.market.Mercado.comprar;
import static com.aulaquest.market.Mercado.dar;
import static com.aulaquest.market.Mercado.editar;
import static com.aulaquest.market.Mercado.escudo;
import static com.aulaquest.market.Mercado.get;
import static com.aulaquest.market.Mercado.id;
import static com.aulaquest.market.Mercado.oferta;
import static com.aulaquest.market.Mercado.ofertas;
import static com.aulaquest.market.Mercado.problema;
import static com.aulaquest.market.Mercado.publicar;
import static com.aulaquest.market.Mercado.tienda;
import static org.assertj.core.api.Assertions.assertThat;

/** Criterio 15: lo de otra organización no existe, ni para su administrador. */
@IntegrationTest
class AislamientoMercadoIT {

	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	AislamientoMercadoIT(TestOrganizations organizations, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void las_ofertas_de_otra_organizacion_no_se_ven_ni_se_editan_ni_se_publican() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		UUID oferta = escudo(curso, 350, 10);
		TestOrganization otra = organizations.create();
		Mercado.Curso cursoOtra = Mercado.curso(otra);

		for (Role rol : new Role[] {Role.ADMIN, Role.PROFESSOR}) {
			problema(ofertas(otra.as(rol), cohorte), 404, "not-found");
			problema(oferta(otra.as(rol), cohorte, oferta), 404, "not-found");
			problema(editar(otra.as(rol), cohorte, oferta, Map.of("price", 1)), 404, "not-found");
			problema(publicar(otra.as(rol), cohorte, "tpl-shield-base", 350, Map.of()), 404, "not-found");
			// Con una cohorte propia y el id de la oferta ajena, tampoco.
			problema(oferta(otra.as(rol), cursoOtra.cohorte().id(), oferta), 404, "not-found");
			problema(editar(otra.as(rol), cursoOtra.cohorte().id(), oferta, Map.of("price", 1)), 404, "not-found");
		}
		assertThat(jdbc.queryForObject("SELECT price FROM market_offer WHERE id = ?", Integer.class, oferta)).isEqualTo(350);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM market_offer WHERE cohort_id = ?", Integer.class, cohorte))
				.isEqualTo(1);
	}

	@Test
	void la_tienda_y_las_compras_de_otra_organizacion_no_existen() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 500);
		UUID oferta = escudo(curso, 350, 10);
		UUID compra = id(comprar(curso.alumno(), cohorte, oferta, "propia").expectStatus().isCreated());
		TestOrganization otra = organizations.create();
		Mercado.Curso cursoOtra = Mercado.curso(otra);
		UUID cohorteOtra = cursoOtra.cohorte().id();
		dar(cursoOtra.docente(), cohorteOtra, cursoOtra.alumnoId(), 500);

		for (RestTestClient cliente : new RestTestClient[] {cursoOtra.alumno(), otra.as(Role.ADMIN)}) {
			problema(tienda(cliente, cohorte), 404, "not-found");
			problema(get(cliente, BASE + "/cohorts/{cohortId}/store/{offerId}", cohorte, oferta), 404, "not-found");
			problema(get(cliente, BASE + "/cohorts/{cohortId}/store/{offerId}", cohorteOtra, oferta), 404, "not-found");
		}
		problema(get(cursoOtra.alumno(), BASE + "/orders/me/{orderId}", compra), 404, "not-found");
		// Comprar la oferta ajena, por su cohorte o por la propia: 404, sin cobrar nada.
		problema(comprar(cursoOtra.alumno(), cohorte, oferta, "ajena-1"), 404, "not-found");
		problema(comprar(cursoOtra.alumno(), cohorteOtra, oferta, "ajena-2"), 404, "not-found");
		// La clave de la compra ajena no le devuelve esa compra a nadie más.
		problema(comprar(cursoOtra.alumno(), cohorteOtra, oferta, "propia"), 404, "not-found");

		assertThat(Mercado.compras(jdbc, cursoOtra.alumnoId())).isZero();
		assertThat(Mercado.cobros(jdbc, cohorteOtra)).isZero();
		assertThat(Mercado.stock(jdbc, oferta)).containsEntry("available_stock", 9).containsEntry("units_sold", 1);
		assertThat(Mercado.items(Mercado.compras(cursoOtra.alumno()).expectStatus().isOk())).isEmpty();
		EconomyInvariants.assertHold(jdbc, cohorte);
		EconomyInvariants.assertHold(jdbc, cohorteOtra);
	}
}
