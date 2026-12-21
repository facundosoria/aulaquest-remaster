package com.aulaquest.community.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.Answer;
import com.aulaquest.community.domain.Comment;
import com.aulaquest.community.domain.Forum;
import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.Report;

/**
 * Las filas bloqueadas ({@code SELECT … FOR UPDATE}) hasta el final de la transacción y <b>leídas de la base
 * después de tener el bloqueo</b>: una consulta con bloqueo de JPA devuelve la instancia que ya estaba cargada
 * en la transacción, con lo que tenía antes de esperar ({@code PLAN.md} §11 n.º 121). Un voto, una respuesta o
 * un comentario nuevo, aceptar y moderar deciden con lo que ven acá.
 *
 * <p>Orden de los bloqueos en todo {@code community}, siempre el mismo: foro (compartido), publicación,
 * respuesta, comentario y, al final, la cohorte ({@code CommunityAccess.resolveForWrite} toma la cohorte para
 * compartir cuando escribe un alumno). Escribir en algo que cuelga de una publicación toma el foro para compartir
 * (un foro archivado no recibe nada) y después la publicación: para actualizarla (responder, comentar la
 * publicación, votarla, aceptar, editarla, borrarla o moderarla) o para compartir cuando lo que se cambia es una
 * respuesta o un comentario (votarla, comentarla, moderarla, validarla): el estado de la publicación decide y no
 * se toca. Lo que se le pregunta a {@code courses} (el estado de la cohorte, si el alumno sigue cursando) se
 * pregunta después de tener estos bloqueos, y la hora se toma después de lo último que se espera.
 *
 * <p>Armar foros (editar, ordenar, archivar) toma el foro para actualizar, o todos los de la cohorte en el orden de su
 * id al ordenarlos, y después la cohorte: un foro se guarda entero, así que quien lo cambia lo relee con el bloqueo
 * puesto y no pisa lo que otro cambió mientras esperaba (un archivo, un título, un orden).
 *
 * <p>Los reportes son hojas: resolver uno toma solo reportes ({@link #lockReports}) y ninguna fila de lo reportado.
 */
public interface RowLocks {

	/** La publicación de la organización del hilo, para cambiar lo compartido (contadores, estado, aceptada). */
	Optional<Post> lockPost(UUID postId);

	/**
	 * La publicación, tomada para compartir: nadie la cambia (ni la bloquea, ni la cierra) hasta el final de la
	 * transacción, pero otros que la leen para votar o comentar una respuesta suya siguen a la par. Es para quien
	 * decide con el estado de la publicación y escribe en una respuesta.
	 */
	Optional<Post> lockPostShared(UUID postId);

	/** El comentario de la organización del hilo; se toma después de lo que lo contiene. */
	Optional<Comment> lockComment(UUID commentId);

	/** La respuesta de la organización del hilo. */
	Optional<Answer> lockAnswer(UUID answerId);

	/**
	 * Un reporte y los demás reportes pendientes sobre lo mismo, bloqueados a la vez y en el orden de su id: dos
	 * moderadores que resuelven reportes distintos de lo mismo se esperan en el mismo orden y no se traban. El
	 * reporte vuelve releído aunque ya estuviera cargado; si ya no está pendiente, {@code others} viene vacío.
	 */
	Optional<LockedReports> lockReports(UUID reportId);

	/** El reporte pedido y los otros pendientes sobre lo mismo, todos bloqueados y releídos. */
	record LockedReports(Report report, List<Report> others) {
	}

	/**
	 * El foro, tomado para compartir: no se archiva hasta el final de la transacción. Es para quien escribe en un
	 * foro (publicar, responder, comentar, votar, editar, borrar, aceptar) después de leer que no está archivado.
	 */
	Optional<Forum> lockForumShared(UUID forumId);

	/** El foro, para cambiarlo (título, descripción, orden, archivo). */
	Optional<Forum> lockForum(UUID forumId);

	/** Todos los foros de la cohorte, para cambiarles el orden, bloqueados en el orden de su id. */
	List<Forum> lockForumsOf(UUID cohortId);
}
