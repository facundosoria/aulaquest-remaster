package com.aulaquest.chat.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.chat.domain.BlockOwner;
import com.aulaquest.chat.domain.Message;
import com.aulaquest.chat.domain.ReadState;
import com.aulaquest.chat.domain.Report;
import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.Sender;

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

	/** El mensaje de la organización del hilo, para ocultarlo o restaurarlo de a un moderador por vez. */
	Optional<Message> lockMessage(UUID messageId);

	/** El reporte, para cerrarlo: dos moderadores a la vez no lo cierran los dos. */
	Optional<Report> lockReport(UUID reportId);

	/** La fila de la cuenta que bloquea, para dar de alta o de baja sus bloqueos de a uno. */
	Optional<BlockOwner> lockBlockOwner(UUID accountId);

	/** La fila de la cuenta que manda, para contar sus envíos de los últimos 5 segundos de a un pedido por vez. */
	Optional<Sender> lockSender(UUID accountId);
}
