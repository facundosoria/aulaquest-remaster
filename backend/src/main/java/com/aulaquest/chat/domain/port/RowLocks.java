package com.aulaquest.chat.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.ReadState;
import com.aulaquest.chat.domain.Room;

/**
 * Las filas bloqueadas ({@code SELECT … FOR UPDATE}) hasta el final de la transacción y <b>leídas de la base
 * después de tener el bloqueo</b>: una consulta con bloqueo de JPA devuelve la instancia que ya estaba cargada en la
 * transacción, con lo que tenía antes de esperar ({@code PLAN.md} §11 n.º 121). Mandar un mensaje decide el número
 * y la hora con lo que ve acá.
 */
public interface RowLocks {

	/** La sala de la organización del hilo, para cambiarla (el número del próximo mensaje). */
	Optional<Room> lockRoom(UUID roomId);

	/** La marca de lectura de la cuenta en la sala, para subirla. */
	Optional<ReadState> lockReadState(UUID roomId, UUID accountId);
}
