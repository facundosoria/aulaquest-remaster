package com.aulaquest.community.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.aulaquest.community.domain.PostTag;

/** Qué etiquetas lleva cada publicación de la organización del hilo. */
public interface PostTags {

	PostTag save(PostTag postTag);

	List<PostTag> findByPostId(UUID postId);

	List<PostTag> findByPostIdIn(Collection<UUID> postIds);

	void delete(PostTag postTag);
}
