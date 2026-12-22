package com.aulaquest.challenges;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.challenges.spi.AttemptCompletion;
import com.aulaquest.challenges.spi.AttemptDirectory;
import com.aulaquest.challenges.spi.AttemptLocks;
import com.aulaquest.challenges.spi.AttemptView;
import com.aulaquest.challenges.spi.OpenAttempt;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lo que repiten los tests de la corrección asíncrona ({@code practical/T1}): hacen de contenido que avisa que la
 * nota está ({@code AttemptCompletion}), con la organización en el hilo como lo haría el módulo del contenido, y
 * miran el intento por el {@code spi} y en la base. No es un bean: cada test la arma con lo que le inyectaron.
 */
public final class Correccion {

	private final AttemptCompletion completion;
	private final AttemptLocks locks;
	private final AttemptDirectory directory;
	private final TransactionTemplate transaction;
	private final JdbcTemplate jdbc;

	public Correccion(AttemptCompletion completion, AttemptLocks locks, AttemptDirectory directory,
			PlatformTransactionManager transactions, JdbcTemplate jdbc) {
		this.completion = completion;
		this.locks = locks;
		this.directory = directory;
		this.transaction = new TransactionTemplate(transactions);
		this.jdbc = jdbc;
	}

	/** El contenido avisa que la nota está, sin transacción propia: {@code complete} abre la suya. */
	public void completar(UUID organizacion, UUID intento) {
		TenantScope.run(organizacion, () -> completion.complete(intento));
	}

	/** El aviso desde una transacción de quien llama que después se deshace. */
	public void completarEnUnaTransaccionQueSeDeshace(UUID organizacion, UUID intento) {
		TenantScope.run(organizacion, () -> transaction.executeWithoutResult(tx -> {
			completion.complete(intento);
			tx.setRollbackOnly();
		}));
	}

	/** Como el contenido cuando va a escribir en el intento: {@code lockOpen} dentro de su transacción. */
	public OpenAttempt bloquearAbierto(UUID organizacion, UUID intento, UUID alumno) {
		return TenantScope.call(organizacion, () -> transaction.execute(status -> locks.lockOpen(intento, alumno)));
	}

	public AttemptView ver(UUID organizacion, UUID intento) {
		return TenantScope.call(organizacion, () -> directory.find(intento)).orElseThrow();
	}

	/** Estado, cierre y las dos columnas de la corrección, de la base. */
	public Map<String, Object> fila(UUID intento) {
		return jdbc.queryForMap("SELECT status, closed_by, grading_requested_by, grading_requested_at IS NOT NULL AS pedida"
				+ " FROM challenges_attempt WHERE id = ?", intento);
	}

	public int asientosDeMonedas(UUID intento) {
		return jdbc.queryForObject("SELECT count(*) FROM economy_coin_entry WHERE reference_id = ?", Integer.class, intento);
	}

	public int asientosDeVida(UUID intento) {
		return jdbc.queryForObject("SELECT count(*) FROM economy_life_entry WHERE reference_id = ?", Integer.class, intento);
	}

	/** Un desafío práctico publicado con el contenido de prueba práctico programado: listo y con esas notas, en orden. */
	public static UUID practicoPublicado(Desafios.Curso curso, ContenidoPractico contenido, Map<String, Object> datos,
			double... notas) {
		Map<String, Object> pedido = new java.util.HashMap<>(datos);
		pedido.put("kind", "PRACTICAL");
		UUID desafio = Desafios.crear(curso.docente(), curso.cohorte().id(), pedido);
		contenido.programar(desafio).notas(notas);
		Desafios.publicar(curso.docente(), desafio).expectStatus().isOk();
		return desafio;
	}
}
