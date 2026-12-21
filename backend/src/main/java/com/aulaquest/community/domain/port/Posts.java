package com.aulaquest.community.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.Post;

/** Las publicaciones de la organización del hilo. Lo compartido se cambia con la fila bloqueada ({@link RowLocks}). */
public interface Posts {

	Post saveAndFlush(Post post);

	Optional<Post> findById(UUID id);

	List<Post> findByIdIn(Collection<UUID> ids);
}
