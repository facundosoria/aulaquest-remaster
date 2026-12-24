/**
 * Única entrada desde otros módulos: interfaces, records y eventos. Nunca entities.
 *
 * <p>Todo trabaja en la organización del hilo y, sin ella, lanza {@link IllegalStateException}. Los
 * rechazos de negocio son {@code ProblemException} con un tipo del catálogo
 * ({@code insufficient-funds}, {@code balance-limit}, {@code account-closed}, {@code life-cap-reached},
 * {@code no-lives-left}, {@code not-found}, {@code conflict}); un pedido mal armado (un monto negativo,
 * un texto de más de 100 caracteres, monedas en un desafío desaprobado) es un error de programación y
 * lanza {@link IllegalArgumentException}.
 *
 * <ul>
 *   <li>{@link com.aulaquest.economy.spi.EconomyAccounts}: leer una cuenta
 *       ({@link com.aulaquest.economy.spi.AccountView}). No abre nada.</li>
 *   <li>{@link com.aulaquest.economy.spi.EconomyLedger}: cobrar ({@code charge} →
 *       {@link com.aulaquest.economy.spi.CoinReceipt}), acreditar vidas compradas
 *       ({@link com.aulaquest.economy.spi.LivesReceipt}) y entregar un ítem
 *       ({@link com.aulaquest.economy.spi.ItemReceipt}). Idempotentes por referencia u orden.</li>
 *   <li>{@link com.aulaquest.economy.spi.ChallengeStakes}: poner una vida en juego, liquidar el
 *       intento, ajustarlo si cambia su nota y liberar la reserva, para {@code challenges}. Cada intento se liquida una sola vez,
 *       aunque no mueva nada: la segunda liquidación devuelve lo mismo, marcada como repetida.</li>
 * </ul>
 *
 * <p><b>Transacción.</b> {@code EconomyLedger} y {@code ChallengeStakes} corren en la de quien llama
 * ({@code MANDATORY}): sin una, {@code IllegalTransactionStateException}. Tiene que poder escribir. Si
 * quien llama se deshace, se deshace el movimiento y no sale ningún evento; la cuenta que se abrió al
 * asegurarla queda.
 *
 * <p><b>La cuenta de {@code economy} es siempre lo último que se bloquea</b> en una transacción. Cada
 * movimiento bloquea la fila de la cuenta hasta el commit; si quien llama bloquea algo suyo después de
 * llamar acá, y otro lo hace al revés, se traban. Por eso: primero lo propio (la oferta, el intento),
 * después {@code economy}. Cuando la cuenta falta o está cerrada por retiro, {@code economy} pregunta
 * antes a {@code courses} con la cohorte bloqueada para compartir ({@code CohortMemberships.confirmStudying}):
 * puede esperar a que termine un retiro o un archivo de esa cohorte que esté en curso.
 *
 * <p>Los eventos están en {@link com.aulaquest.economy.spi.event}.
 */
package com.aulaquest.economy.spi;
