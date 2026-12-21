package com.aulaquest.community.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.community.application.ThreadDetails.PostDetails;
import com.aulaquest.community.application.ThreadDetails.PostSummaryDetails;
import com.aulaquest.community.domain.FeedFilter;
import com.aulaquest.community.domain.FeedTab;
import com.aulaquest.community.domain.Forum;
import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.PostTag;
import com.aulaquest.community.domain.Tag;
import com.aulaquest.community.domain.TagCount;
import com.aulaquest.community.domain.port.Feed;
import com.aulaquest.community.domain.port.Posts;
import com.aulaquest.community.domain.port.PostTags;
import com.aulaquest.community.domain.port.Tags;
import com.aulaquest.community.domain.rules.ContentLimits;
import com.aulaquest.community.domain.rules.TagNames;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Las publicaciones (preguntas) de los foros de una cohorte: el listado con sus tres pestañas, el hilo, y crear,
 * editar y borrar lo propio. Todo lo que cambia pasa por {@link ContentLocks} y por {@link CommunityAccess}, que
 * decide con la cohorte como está después de esperar los bloqueos; la hora se toma después de los dos.
 *
 * <p>Las etiquetas se crean al usarse. Dos publicaciones que estrenan la misma etiqueta a la vez chocan contra el
 * único (cohorte, nombre): la que pierde se deshace entera y vuelve a empezar, ya con la etiqueta creada.
 */
@Service
public class PostService {

	/** El único del nombre de la etiqueta en su cohorte, con el nombre que le da la migración. */
	static final String TAG_CONSTRAINT = "community_tag_name_key";
	/** Cada vuelta perdida es una etiqueta nueva que otro creó, y una publicación lleva como mucho cinco. */
	private static final int MAX_ATTEMPTS = TagNames.MAX_TAGS + 2;
	/** Cuántas etiquetas devuelve la lista de la cohorte. */
	static final int MAX_TAGS_LISTED = 200;

	private final Posts posts;
	private final Tags tags;
	private final PostTags postTags;
	private final Feed feed;
	private final ContentLocks locks;
	private final CommunityAccess access;
	private final ThreadViews views;
	private final TransactionTemplate transaction;
	private final TransactionTemplate readOnly;
	private final Clock clock;

	public PostService(Posts posts, Tags tags, PostTags postTags, Feed feed, ContentLocks locks, CommunityAccess access,
			ThreadViews views, PlatformTransactionManager transactions, Clock clock) {
		this.posts = posts;
		this.tags = tags;
		this.postTags = postTags;
		this.feed = feed;
		this.locks = locks;
		this.access = access;
		this.views = views;
		this.transaction = new TransactionTemplate(transactions);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
		this.clock = clock;
	}

	/**
	 * Las publicaciones de la cohorte, de a páginas. Lo borrado no está; lo oculto solo para quien modera y su autor.
	 *
	 * @param forumId solo ese foro, o {@code null}
	 * @param tag solo esa etiqueta (se normaliza como al ponerla), o {@code null}
	 * @param tab {@code null} es {@link FeedTab#RECENT}
	 */
	public Page<PostSummaryDetails> feed(AuthenticatedUser user, UUID cohortId, UUID forumId, String tag, FeedTab tab,
			int page, int size) {
		Pageable pageable = Pages.request(page, size, Sort.unsorted());
		String key = tag == null || tag.isBlank() ? null : TagNames.key(tag);
		return readOnly.execute(status -> {
			CommunityAccess.Resolved resolved = access.resolve(cohortId, user);
			ThreadGuards.requireCanRead(resolved.standing());
			UUID tagId = null;
			if (key != null) {
				Optional<Tag> found = tags.findByCohortIdAndName(cohortId, key);
				if (found.isEmpty()) {
					return new PageImpl<>(List.of(), pageable, 0);
				}
				tagId = found.get().id();
			}
			Page<Post> found = feed.find(new FeedFilter(cohortId, forumId, tagId, tab == null ? FeedTab.RECENT : tab,
					user.accountId(), resolved.standing().seesHidden()), page, size);
			return new PageImpl<>(views.summaries(found.getContent()), pageable, found.getTotalElements());
		});
	}

	/** Las etiquetas más usadas de la cohorte (hasta 200), con en cuántas publicaciones a la vista están. */
	public List<TagCount> tags(AuthenticatedUser user, UUID cohortId) {
		return readOnly.execute(status -> {
			ThreadGuards.requireCanRead(access.resolve(cohortId, user).standing());
			return tags.mostUsed(cohortId, PageRequest.of(0, MAX_TAGS_LISTED));
		});
	}

	/** El hilo: la publicación y sus comentarios. Las respuestas van aparte, de a páginas. */
	public PostDetails get(AuthenticatedUser user, UUID postId) {
		return readOnly.execute(status -> {
			Post post = posts.findById(postId).orElseThrow(ThreadGuards::postNotFound);
			CommunityAccess.Resolved resolved = access.resolve(post.cohortId(), user);
			ThreadGuards.requireCanRead(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			return views.post(post, resolved.standing(), user.accountId());
		});
	}

	/** Publica una pregunta en un foro que no está archivado. */
	public PostDetails create(AuthenticatedUser user, UUID forumId, PostInput input) {
		String title = ContentLimits.postTitle(input.title());
		String body = ContentLimits.body(input.body());
		List<String> keys = TagNames.keys(input.tags());
		for (int attempt = 1;; attempt++) {
			try {
				return transaction.execute(status -> createOnce(user, forumId, title, body, keys));
			} catch (DataIntegrityViolationException otherCreatedFirst) {
				if (!UniqueKeys.violated(otherCreatedFirst, TAG_CONSTRAINT) || attempt >= MAX_ATTEMPTS) {
					throw otherCreatedFirst;
				}
			}
		}
	}

	private PostDetails createOnce(AuthenticatedUser user, UUID forumId, String title, String body, List<String> keys) {
		Forum forum = locks.forum(forumId);
		CommunityAccess.Resolved resolved = access.resolveForWrite(forum.cohortId(), user);
		ThreadGuards.requireCanPost(resolved.standing());
		ThreadGuards.requireWritableIn(resolved, forum);
		Instant now = now();
		Post post = posts.saveAndFlush(new Post(forum.cohortId(), forum.id(), user.accountId(), title, body, now));
		for (String key : keys) {
			Tag tag = tag(forum.cohortId(), key, now);
			postTags.save(new PostTag(post.id(), tag.id()));
		}
		return views.post(post, resolved.standing(), user.accountId());
	}

	/**
	 * Edita lo propio: título, cuerpo y etiquetas; lo que no viene queda como estaba (una lista vacía saca todas las
	 * etiquetas). No se edita una publicación bloqueada ni una que la moderación ocultó.
	 */
	public PostDetails update(AuthenticatedUser user, UUID postId, PostInput input) {
		if (input.title() == null && input.body() == null && input.tags() == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta qué cambiar: título, cuerpo o etiquetas.");
		}
		String title = input.title() == null ? null : ContentLimits.postTitle(input.title());
		String body = input.body() == null ? null : ContentLimits.body(input.body());
		List<String> keys = input.tags() == null ? null : TagNames.keys(input.tags());
		for (int attempt = 1;; attempt++) {
			try {
				return transaction.execute(status -> updateOnce(user, postId, title, body, keys));
			} catch (DataIntegrityViolationException otherCreatedFirst) {
				if (!UniqueKeys.violated(otherCreatedFirst, TAG_CONSTRAINT) || attempt >= MAX_ATTEMPTS) {
					throw otherCreatedFirst;
				}
			}
		}
	}

	private PostDetails updateOnce(AuthenticatedUser user, UUID postId, String title, String body, List<String> keys) {
		ContentLocks.Locked locked = locks.post(postId);
		Post post = locked.post();
		CommunityAccess.Resolved resolved = access.resolveForWrite(post.cohortId(), user);
		ThreadGuards.requireCanPost(resolved.standing());
		ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
		ThreadGuards.requireAuthor(post.authorId(), user.accountId());
		ThreadGuards.requireWritableIn(resolved, locked.forum());
		ThreadGuards.requireNotHidden(post.hidden());
		ThreadGuards.requireNotLocked(post, "La publicación está bloqueada: no se edita.");
		Instant now = now();
		post.edit(title == null ? post.title() : title, body == null ? post.body() : body, now);
		posts.saveAndFlush(post);
		if (keys != null) {
			replaceTags(post, keys, now);
		}
		return views.post(post, resolved.standing(), user.accountId());
	}

	/** Borra lo propio (borrado lógico): deja de verse para todos. Una publicación oculta por la moderación no se borra. */
	public void delete(AuthenticatedUser user, UUID postId) {
		transaction.executeWithoutResult(status -> {
			ContentLocks.Locked locked = locks.post(postId);
			Post post = locked.post();
			CommunityAccess.Resolved resolved = access.resolveForWrite(post.cohortId(), user);
			ThreadGuards.requireCanPost(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			ThreadGuards.requireAuthor(post.authorId(), user.accountId());
			ThreadGuards.requireWritableIn(resolved, locked.forum());
			ThreadGuards.requireNotHidden(post.hidden());
			post.delete(now());
			posts.saveAndFlush(post);
		});
	}

	/** Deja exactamente esas etiquetas: saca las que sobran y suma las que faltan (sin borrar y volver a poner la misma). */
	private void replaceTags(Post post, List<String> keys, Instant now) {
		List<PostTag> current = postTags.findByPostId(post.id());
		Set<UUID> wanted = new HashSet<>();
		List<Tag> wantedTags = new ArrayList<>();
		for (String key : keys) {
			Tag tag = tag(post.cohortId(), key, now);
			wanted.add(tag.id());
			wantedTags.add(tag);
		}
		Set<UUID> present = new HashSet<>();
		for (PostTag link : current) {
			if (wanted.contains(link.tagId())) {
				present.add(link.tagId());
			} else {
				postTags.delete(link);
			}
		}
		for (Tag tag : wantedTags) {
			if (!present.contains(tag.id())) {
				postTags.save(new PostTag(post.id(), tag.id()));
			}
		}
	}

	private Tag tag(UUID cohortId, String key, Instant now) {
		Optional<Tag> existing = tags.findByCohortIdAndName(cohortId, key);
		return existing.isPresent() ? existing.get() : tags.saveAndFlush(new Tag(cohortId, key, now));
	}

	/** La hora, después de los bloqueos y de lo que se le preguntó a {@code courses}. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}
}
