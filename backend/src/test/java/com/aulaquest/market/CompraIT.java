package com.aulaquest.market;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.aulaquest.economy.EconomyInvariants;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.market.spi.event.PurchaseConfirmed;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import static com.aulaquest.market.Mercado.BASE;
import static com.aulaquest.market.Mercado.body;
import static com.aulaquest.market.Mercado.comprar;
import static com.aulaquest.market.Mercado.compras;
import static com.aulaquest.market.Mercado.cuenta;
import static com.aulaquest.market.Mercado.dar;
import static com.aulaquest.market.Mercado.editar;
import static com.aulaquest.market.Mercado.escudo;
import static com.aulaquest.market.Mercado.get;
import static com.aulaquest.market.Mercado.id;
import static com.aulaquest.market.Mercado.items;
import static com.aulaquest.market.Mercado.problema;
import static com.aulaquest.market.Mercado.publicar;
import static com.aulaquest.market.Mercado.stock;
import static com.aulaquest.market.Mercado.tienda;
import static org.assertj.core.api.Assertions.assertThat;

/** La tienda y la compra directa: criterios 1 (la tienda), 6 a 8 y 11 a 14 de la spec. */
@IntegrationTest
public class CompraIT {

	private final TestOrganizations organizations;
	private final Mercado mercado;
	private final JdbcTemplate jdbc;
	private final Oyente oyente;

	@Autowired
	CompraIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, JdbcTemplate jdbc,
			Oyente oyente) {
		this.organizations = organizations;
		this.mercado = new Mercado(accounts, http);
		this.jdbc = jdbc;
		this.oyente = oyente;
	}

	/** Criterio 1, la tienda: la oferta que publica el docente aparece en la tienda del alumno de esa cohorte. */
	@Test
	void la_oferta_publicada_aparece_en_la_tienda_del_alumno() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID oferta = escudo(curso, 350, 10);

		List<Map<String, Object>> tienda = items(tienda(curso.alumno(), curso.cohorte().id()).expectStatus().isOk());

		assertThat(tienda).singleElement().satisfies(o -> assertThat(o).containsEntry("id", oferta.toString())
				.containsEntry("itemType", "SHIELD").containsEntry("uses", 2).containsEntry("price", 350)
				.containsEntry("availableStock", 10).containsEntry("purchasable", true));
		assertThat(body(get(curso.alumno(), BASE + "/cohorts/{c}/store/{o}", curso.cohorte().id(), oferta)
				.expectStatus().isOk())).containsEntry("purchasable", true);
	}

	/** Criterio 6. */
	@Test
	void el_alumno_compra_un_escudo_y_queda_todo_en_su_lugar() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 500);
		UUID oferta = escudo(curso, 350, 10);

		Map<String, Object> compra = body(comprar(curso.alumno(), cohorte, oferta, "clave-1").expectStatus().isCreated());

		assertThat(compra).containsEntry("status", "CONFIRMED").containsEntry("price", 350).containsEntry("quantity", 1)
				.containsEntry("itemType", "SHIELD").containsEntry("offerId", oferta.toString())
				.containsEntry("idempotencyKey", "clave-1");
		UUID compraId = UUID.fromString((String) compra.get("id"));
		assertThat(new BigDecimal(cuenta(jdbc, cohorte, curso.alumnoId()).get("balance").toString()))
				.isEqualByComparingTo("150");
		assertThat(jdbc.queryForList("SELECT e.amount, e.reference_id FROM economy_coin_entry e JOIN economy_account a"
				+ " ON a.id = e.account_id WHERE a.cohort_id = ? AND e.type = 'PURCHASE_DEBIT'", cohorte))
				.singleElement().satisfies(asiento -> {
					assertThat((BigDecimal) asiento.get("amount")).isEqualByComparingTo("-350");
					assertThat(asiento.get("reference_id")).isEqualTo(compraId);
				});
		List<Map<String, Object>> inventario = items(get(curso.alumno(),
				"/api/v1/economy/cohorts/{c}/accounts/me/items", cohorte).expectStatus().isOk());
		assertThat(inventario).singleElement().satisfies(item -> assertThat(item)
				.containsEntry("id", compra.get("itemId")).containsEntry("itemType", "SHIELD")
				.containsEntry("uses", 2).containsEntry("challengeScope", "PRACTICAL_ONLY"));
		assertThat(stock(jdbc, oferta)).containsEntry("available_stock", 9).containsEntry("units_sold", 1);
		assertThat(oyente.de(curso.alumnoId())).singleElement().satisfies(evento -> {
			assertThat(evento.orderId()).isEqualTo(compraId);
			assertThat(evento.offerId()).isEqualTo(oferta);
			assertThat(evento.organizationId()).isEqualTo(curso.escuela().id());
			assertThat(evento.cohortId()).isEqualTo(cohorte);
			assertThat(evento.itemType()).isEqualTo("SHIELD");
			assertThat(evento.price()).isEqualTo(350);
		});
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	/** Criterio 7. */
	@Test
	void la_misma_clave_devuelve_la_misma_compra_sin_cobrar_otra_vez_y_con_otra_oferta_es_409() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 1000);
		UUID oferta = escudo(curso, 350, 10);
		UUID otra = escudo(curso, 100, null);
		UUID compra = id(comprar(curso.alumno(), cohorte, oferta, "doble-clic").expectStatus().isCreated());

		Map<String, Object> repetida = body(comprar(curso.alumno(), cohorte, oferta, "doble-clic").expectStatus().isOk());

		assertThat(repetida).containsEntry("id", compra.toString()).containsEntry("status", "CONFIRMED");
		assertThat(Mercado.cobros(jdbc, cohorte)).isEqualTo(1);
		assertThat(stock(jdbc, oferta)).containsEntry("available_stock", 9).containsEntry("units_sold", 1);
		problema(comprar(curso.alumno(), cohorte, otra, "doble-clic"), 409, "conflict");
		assertThat(Mercado.cobros(jdbc, cohorte)).isEqualTo(1);
		assertThat(stock(jdbc, otra)).containsEntry("units_sold", 0);
		assertThat(oyente.de(curso.alumnoId())).hasSize(1);
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	/** La clave tiene su tope en la columna: 100 caracteres de más de un byte entran; 101, 400. */
	@Test
	void la_clave_de_100_caracteres_entra_y_la_de_101_no() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 1000);
		UUID oferta = escudo(curso, 100, null);

		problema(comprar(curso.alumno(), cohorte, oferta, "한".repeat(101)), 400, "validation-error");
		problema(comprar(curso.alumno(), cohorte, oferta, " "), 400, "validation-error");
		assertThat(body(comprar(curso.alumno(), cohorte, oferta, "한".repeat(100)).expectStatus().isCreated()))
				.containsEntry("idempotencyKey", "한".repeat(100));
		assertThat(jdbc.queryForObject("SELECT idempotency_key FROM market_order WHERE student_id = ?", String.class,
				curso.alumnoId())).isEqualTo("한".repeat(100));
	}

	/** Criterio 8. */
	@Test
	void sin_saldo_no_compra_y_no_cambia_nada() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 100);
		UUID oferta = escudo(curso, 350, 10);

		problema(comprar(curso.alumno(), cohorte, oferta, "k"), 409, "insufficient-funds");

		assertThat(new BigDecimal(cuenta(jdbc, cohorte, curso.alumnoId()).get("balance").toString()))
				.isEqualByComparingTo("100");
		assertThat(stock(jdbc, oferta)).containsEntry("available_stock", 10).containsEntry("units_sold", 0);
		assertThat(Mercado.compras(jdbc, curso.alumnoId())).isZero();
		assertThat(oyente.de(curso.alumnoId())).isEmpty();
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	/** Criterio 11: cada motivo, y nada cambia. */
	@Test
	void desactivada_vencida_agotada_o_de_otra_cohorte_no_se_compra() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 5000);
		UUID desactivada = escudo(curso, 100, null);
		editar(curso.docente(), cohorte, desactivada, Map.of("active", false)).expectStatus().isOk();
		UUID vencida = escudo(curso, 100, null);
		jdbc.update("UPDATE market_offer SET expires_at = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(1)),
				vencida);
		UUID agotada = escudo(curso, 100, 1);
		Mercado.Cuenta otro = mercado.alumno(curso, "Otro");
		dar(curso.docente(), cohorte, otro.id(), 100);
		comprar(otro.client(), cohorte, agotada, "la-ultima").expectStatus().isCreated();
		Mercado.Cohorte otraCohorte = Mercado.cohorteActiva(curso.docente());
		UUID deOtraCohorte = id(publicar(curso.docente(), otraCohorte.id(), "tpl-shield-base", 100, Map.of())
				.expectStatus().isCreated());

		noDisponible(comprar(curso.alumno(), cohorte, desactivada, "a"), "INACTIVE");
		noDisponible(comprar(curso.alumno(), cohorte, vencida, "b"), "EXPIRED");
		noDisponible(comprar(curso.alumno(), cohorte, agotada, "c"), "SOLD_OUT");
		problema(comprar(curso.alumno(), cohorte, deOtraCohorte, "d"), 404, "not-found");
		problema(comprar(curso.alumno(), cohorte, UUID.randomUUID(), "e"), 404, "not-found");

		assertThat(new BigDecimal(cuenta(jdbc, cohorte, curso.alumnoId()).get("balance").toString()))
				.isEqualByComparingTo("5000");
		assertThat(Mercado.compras(jdbc, curso.alumnoId())).isZero();
		// En la tienda: la agotada está, sin poder comprarse; la desactivada y la vencida no están.
		assertThat(items(tienda(curso.alumno(), cohorte).expectStatus().isOk())).singleElement()
				.satisfies(o -> assertThat(o).containsEntry("id", agotada.toString()).containsEntry("purchasable", false)
						.containsEntry("unavailableReason", "SOLD_OUT").containsEntry("availableStock", 0));
		problema(get(curso.alumno(), BASE + "/cohorts/{c}/store/{o}", cohorte, vencida), 404, "not-found");
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	/**
	 * Criterio 11, la cohorte que ya no está activa. El archivo cierra las cuentas de economy por un evento; si ese
	 * evento se hubiera perdido, la compra igual lo ve, porque le pregunta a courses en el momento: se simula
	 * reabriendo la cuenta a mano.
	 */
	@Test
	void en_una_cohorte_archivada_no_se_compra_aunque_la_cuenta_siga_abierta() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 500);
		UUID oferta = escudo(curso, 350, 10);
		Mercado.archivar(curso.docente(), curso.cohorte(), curso.inscripcion());
		jdbc.update("UPDATE economy_account SET status = 'OPEN', closed_at = NULL, withdrawn_at_archive = false"
				+ " WHERE cohort_id = ?", cohorte);

		noDisponible(comprar(curso.alumno(), cohorte, oferta, "k"), "COHORT_NOT_ACTIVE");

		assertThat(Mercado.cobros(jdbc, cohorte)).isZero();
		assertThat(stock(jdbc, oferta)).containsEntry("units_sold", 0);
		assertThat(items(tienda(curso.alumno(), cohorte).expectStatus().isOk())).singleElement()
				.satisfies(o -> assertThat(o).containsEntry("purchasable", false)
						.containsEntry("unavailableReason", "COHORT_NOT_ACTIVE"));
	}

	/** Criterio 12: el cobro va antes que la entrega, y el rechazo de la entrega deshace el cobro. */
	@Test
	void con_las_vidas_al_maximo_no_compra_una_vida_y_no_se_le_cobra() {
		TestOrganization escuela = organizations.create();
		Mercado.vidas(escuela, 2, 3);
		Mercado.Curso curso = Mercado.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 1000);
		UUID pocion = id(publicar(curso.docente(), cohorte, "tpl-life-potion", 500, Map.of("totalStock", 10))
				.expectStatus().isCreated());
		assertThat(cuenta(jdbc, cohorte, curso.alumnoId())).containsEntry("lives", 2);

		Map<String, Object> compra = body(comprar(curso.alumno(), cohorte, pocion, "vida-1").expectStatus().isCreated());
		assertThat(compra).containsEntry("itemType", "LIFE");
		assertThat(compra.get("itemId")).isNull();
		assertThat(cuenta(jdbc, cohorte, curso.alumnoId())).containsEntry("lives", 3);

		problema(comprar(curso.alumno(), cohorte, pocion, "vida-2"), 409, "life-cap-reached");

		assertThat(cuenta(jdbc, cohorte, curso.alumnoId())).containsEntry("lives", 3);
		assertThat(new BigDecimal(cuenta(jdbc, cohorte, curso.alumnoId()).get("balance").toString()))
				.isEqualByComparingTo("500");
		assertThat(Mercado.cobros(jdbc, cohorte)).isEqualTo(1);
		assertThat(stock(jdbc, pocion)).containsEntry("available_stock", 9).containsEntry("units_sold", 1);
		assertThat(Mercado.compras(jdbc, curso.alumnoId())).isEqualTo(1);
		EconomyInvariants.assertHold(jdbc, cohorte);
	}

	/** Criterio 13: compra solo el alumno validado; la tienda la ven él y el administrador. */
	@Test
	void solo_compra_el_alumno_validado_y_la_tienda_no_la_ven_docente_ni_gestor() {
		TestOrganization escuela = organizations.create();
		Mercado.Curso curso = Mercado.curso(escuela);
		UUID cohorte = curso.cohorte().id();
		UUID oferta = escudo(curso, 100, null);
		Mercado.Cuenta pendiente = mercado.cuenta(escuela, Role.STUDENT, "Pendiente");
		Mercado.pendiente(pendiente.client(), curso.cohorte());
		Mercado.Cuenta retirado = mercado.alumno(curso, "Retirado");
		dar(curso.docente(), cohorte, retirado.id(), 500);
		UUID inscripcionRetirado = jdbc.queryForObject("SELECT id FROM courses_enrollment WHERE cohort_id = ?"
				+ " AND account_id = ? AND active", UUID.class, cohorte, retirado.id());
		Mercado.retirar(curso.docente(), inscripcionRetirado);
		// Como si el evento del retiro no hubiera cerrado la cuenta: la compra le pregunta a courses igual.
		jdbc.update("UPDATE economy_account SET status = 'OPEN', closed_at = NULL WHERE cohort_id = ? AND student_id = ?",
				cohorte, retirado.id());
		Mercado.Cuenta gestor = mercado.cuenta(escuela, Role.GESTOR, "Gestor");
		Mercado.asignar(curso.docente(), curso.cohorte(), gestor.id(), "GESTOR");

		for (RestTestClient sinCompra : List.of(pendiente.client(), retirado.client(), curso.docente(), gestor.client(),
				escuela.as(Role.ADMIN), escuela.as(Role.GESTOR))) {
			problema(comprar(sinCompra, cohorte, oferta, "k"), 403, "forbidden");
		}
		problema(tienda(curso.docente(), cohorte), 403, "forbidden");
		problema(tienda(gestor.client(), cohorte), 403, "forbidden");
		problema(tienda(pendiente.client(), cohorte), 403, "forbidden");
		problema(tienda(retirado.client(), cohorte), 403, "forbidden");
		assertThat(items(tienda(escuela.as(Role.ADMIN), cohorte).expectStatus().isOk())).hasSize(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM market_order WHERE cohort_id = ?", Integer.class, cohorte))
				.isZero();
		assertThat(Mercado.cobros(jdbc, cohorte)).isZero();
	}

	/** Criterio 14. */
	@Test
	void el_alumno_ve_solo_sus_compras_de_la_mas_nueva_a_la_mas_vieja() {
		Mercado.Curso curso = Mercado.curso(organizations.create());
		UUID cohorte = curso.cohorte().id();
		dar(curso.docente(), cohorte, curso.alumnoId(), 1000);
		UUID oferta = escudo(curso, 100, null);
		UUID primera = id(comprar(curso.alumno(), cohorte, oferta, "1").expectStatus().isCreated());
		UUID segunda = id(comprar(curso.alumno(), cohorte, oferta, "2").expectStatus().isCreated());
		Mercado.Cuenta otro = mercado.alumno(curso, "Otro");
		dar(curso.docente(), cohorte, otro.id(), 100);
		UUID ajena = id(comprar(otro.client(), cohorte, oferta, "1").expectStatus().isCreated());

		assertThat(items(compras(curso.alumno()).expectStatus().isOk())).extracting(c -> c.get("id"))
				.containsExactly(segunda.toString(), primera.toString());
		assertThat(items(get(curso.alumno(), BASE + "/orders/me?cohortId={c}", cohorte))).hasSize(2);
		assertThat(items(get(curso.alumno(), BASE + "/orders/me?cohortId={c}", UUID.randomUUID()))).isEmpty();
		assertThat(body(get(curso.alumno(), BASE + "/orders/me/{id}", primera).expectStatus().isOk()))
				.containsEntry("id", primera.toString());
		problema(get(curso.alumno(), BASE + "/orders/me/{id}", ajena), 404, "not-found");
		problema(compras(curso.docente()), 403, "forbidden");
	}

	private static void noDisponible(RestTestClient.ResponseSpec response, String motivo) {
		response.expectStatus().isEqualTo(409).expectBody().jsonPath("$.type").isEqualTo(Mercado.PROBLEM + "offer-unavailable")
				.jsonPath("$.reason").isEqualTo(motivo);
	}

	/**
	 * Registra los {@code PurchaseConfirmed} que llegan después del commit, como los recibiría otro módulo. Es un
	 * bean de {@code PostgresTestConfiguration}.
	 */
	public static final class Oyente {

		private final List<PurchaseConfirmed> received = new CopyOnWriteArrayList<>();

		@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
		public void on(PurchaseConfirmed event) {
			received.add(event);
		}

		/** Los de ese alumno, en el orden en que llegaron. */
		public List<PurchaseConfirmed> de(UUID studentId) {
			return received.stream().filter(event -> studentId.equals(event.studentId())).toList();
		}
	}
}
