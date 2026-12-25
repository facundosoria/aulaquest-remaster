package com.aulaquest.identity.spi;

import java.util.List;

/**
 * Para que otro módulo invite a un alumno de la organización del hilo ({@code TenantScope}). No pregunta quién pide:
 * eso lo decide quien llama. Siempre invita con rol alumno y nunca toca cuentas de otra organización.
 */
public interface StudentInvitations {

	/**
	 * Lo que impediría crear la cuenta, con las reglas de correo, nombres, apellidos y dominio permitido de las
	 * cuentas. Solo mira los datos: no dice si el correo ya tiene cuenta.
	 *
	 * @return vacía si la cuenta se podría crear
	 */
	List<Problem> problemsWith(String email, String firstNames, String lastNames);

	/**
	 * La misma comprobación que {@link #problemsWith}, para muchas filas: lo de la organización se consulta una sola
	 * vez, al pedirla. Vale para esta operación: no se guarda para otra.
	 */
	Check check();

	/** Ver {@link #check}. */
	interface Check {

		List<Problem> problemsWith(String email, String firstNames, String lastNames);
	}

	/**
	 * Crea la cuenta pendiente y le manda su enlace, o le manda uno nuevo a la que ya estaba pendiente (el anterior
	 * deja de servir; hasta 3 veces cada 15 minutos por cuenta, después no manda nada y sigue valiendo el último).
	 * Los nombres de una cuenta que ya existe no se cambian.
	 *
	 * <p>Deja tomadas la organización y la cuenta hasta el final de la transacción de quien llama: conviene una
	 * persona por transacción y llamarlo con los bloqueos propios ya tomados.
	 *
	 * <p>Falla en dos carreras: si a la vez alguien crea esa cuenta por otro camino (una invitación a mano), lanza un
	 * 409; si a la vez llega el primer reenvío a mano de esa cuenta, lanza
	 * {@code DataIntegrityViolationException}, que puede salir recién al confirmar. En los dos casos la transacción de
	 * quien llama queda inservible, esta llamada no manda nada, y alcanza con reintentar una vez en otra nueva.
	 *
	 * <p>El resultado distingue más de lo que se le puede contar a quien no administra cuentas: no hay que mostrarlo
	 * tal cual.
	 *
	 * @throws org.springframework.transaction.IllegalTransactionStateException sin transacción abierta
	 * @throws IllegalStateException si el hilo no tiene organización
	 */
	Result invite(String email, String firstNames, String lastNames);

	/**
	 * Lo mismo que {@link #invite}, diciendo además si salió un correo: con el cupo de reenvíos agotado no sale.
	 *
	 * @param selfRequested la pidió la propia persona: su reenvío se cuenta aparte, así no le gasta el cupo al
	 * personal que la invita a mano
	 */
	Delivery deliver(String email, String firstNames, String lastNames, boolean selfRequested);

	record Delivery(Result result, boolean mailed) {
	}

	/**
	 * @param field {@code email}, {@code first_names} o {@code last_names}
	 * @param code {@code invalid_email}, {@code domain_not_allowed} o {@code invalid_name}
	 */
	record Problem(String field, String code) {
	}

	enum Result {
		/** Tiene una invitación para activar su cuenta. */
		INVITED,
		/** Ya es un alumno con la cuenta activada: no se le manda nada. */
		ALREADY_ACTIVE,
		/** Ese correo es de una cuenta que no es de alumno. */
		NOT_A_STUDENT,
		/** No pasa {@link #problemsWith}. */
		INVALID,
		/** Suspendida o dada de baja, o la organización está suspendida. */
		BLOCKED
	}
}
