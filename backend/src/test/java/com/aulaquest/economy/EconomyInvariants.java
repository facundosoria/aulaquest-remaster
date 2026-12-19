package com.aulaquest.economy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lo que vale para toda cuenta después de cualquier flujo (criterio 5), leído de la base con SQL, sin
 * pasar por las entities: el saldo es la suma de su libro y el último asiento dejó ese saldo; las vidas
 * son la suma de su libro; las reservadas son las reservas pendientes y nunca más que las vidas.
 * Basado en {@code services/accounting/.../support/AccountInvariants.java} del sistema viejo.
 */
public final class EconomyInvariants {

	private EconomyInvariants() {
	}

	/** Revisa todas las cuentas de la cohorte; tiene que haber al menos una. */
	public static void assertHold(JdbcTemplate jdbc, UUID cohortId) {
		List<Map<String, Object>> cuentas = jdbc.queryForList(
				"SELECT id, balance, lives, reserved_lives FROM economy_account WHERE cohort_id = ?", cohortId);
		assertThat(cuentas).as("cuentas de la cohorte " + cohortId).isNotEmpty();
		List<String> rotas = new ArrayList<>();
		for (Map<String, Object> cuenta : cuentas) {
			rotas.addAll(broken(jdbc, cuenta));
		}
		assertThat(rotas).as("invariantes de economy").isEmpty();
	}

	private static List<String> broken(JdbcTemplate jdbc, Map<String, Object> cuenta) {
		UUID id = (UUID) cuenta.get("id");
		BigDecimal saldo = (BigDecimal) cuenta.get("balance");
		int vidas = ((Number) cuenta.get("lives")).intValue();
		int reservadas = ((Number) cuenta.get("reserved_lives")).intValue();
		List<String> rotas = new ArrayList<>();

		BigDecimal libro = jdbc.queryForObject(
				"SELECT COALESCE(SUM(amount), 0) FROM economy_coin_entry WHERE account_id = ?", BigDecimal.class, id);
		if (saldo.compareTo(libro) != 0) {
			rotas.add(id + ": saldo " + saldo + " pero el libro suma " + libro);
		}
		List<BigDecimal> ultimos = jdbc.queryForList("SELECT balance_after FROM economy_coin_entry WHERE account_id = ?"
				+ " AND created_at = (SELECT MAX(created_at) FROM economy_coin_entry WHERE account_id = ?)",
				BigDecimal.class, id, id);
		if (!ultimos.isEmpty() && ultimos.stream().noneMatch(after -> after.compareTo(saldo) == 0)) {
			rotas.add(id + ": saldo " + saldo + " pero el último asiento dejó " + ultimos);
		}
		long libroVidas = jdbc.queryForObject(
				"SELECT COALESCE(SUM(quantity), 0) FROM economy_life_entry WHERE account_id = ?", Long.class, id);
		if (vidas != libroVidas) {
			rotas.add(id + ": " + vidas + " vidas pero el libro suma " + libroVidas);
		}
		long pendientes = jdbc.queryForObject(
				"SELECT COUNT(*) FROM economy_life_hold WHERE account_id = ? AND status = 'PENDING'", Long.class, id);
		if (reservadas != pendientes) {
			rotas.add(id + ": " + reservadas + " reservadas pero hay " + pendientes + " reservas pendientes");
		}
		if (reservadas > vidas || saldo.signum() < 0 || vidas < 0) {
			rotas.add(id + ": un contador fuera de rango: saldo " + saldo + ", vidas " + vidas + ", reservadas " + reservadas);
		}
		return rotas;
	}
}
