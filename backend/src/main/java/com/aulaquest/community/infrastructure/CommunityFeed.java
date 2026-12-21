package com.aulaquest.community.infrastructure;

import java.util.ArrayList;
import java.util.List;

import com.aulaquest.community.domain.FeedFilter;
import com.aulaquest.community.domain.FeedTab;
import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.PostTag;
import com.aulaquest.community.domain.port.Feed;
import com.aulaquest.platform.spi.page.Pages;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.AbstractQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/**
 * El listado de publicaciones: un filtro opcional por foro y por etiqueta, la pestaña y lo que ve quien mira. Se
 * arma con la API de criterios porque cada filtro es opcional y un {@code :x IS NULL} sobre un uuid no se deja
 * tipar en PostgreSQL; la organización la pone {@code @TenantId}, como en cualquier consulta.
 */
@Component
class CommunityFeed implements Feed {

	private final EntityManager entityManager;

	CommunityFeed(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	@Override
	public Page<Post> find(FeedFilter filter, int page, int size) {
		Pageable pageable = Pages.request(page, size, Sort.unsorted());
		CriteriaBuilder cb = entityManager.getCriteriaBuilder();

		CriteriaQuery<Long> counting = cb.createQuery(Long.class);
		Root<Post> countRoot = counting.from(Post.class);
		counting.select(cb.count(countRoot)).where(predicates(cb, counting, countRoot, filter));
		long total = entityManager.createQuery(counting).getSingleResult();
		if (total == 0 || pageable.getOffset() >= total) {
			return new PageImpl<>(List.of(), pageable, total);
		}

		CriteriaQuery<Post> selecting = cb.createQuery(Post.class);
		Root<Post> root = selecting.from(Post.class);
		selecting.select(root).where(predicates(cb, selecting, root, filter)).orderBy(order(cb, root, filter.tab()));
		List<Post> content = entityManager.createQuery(selecting).setFirstResult((int) pageable.getOffset())
				.setMaxResults(pageable.getPageSize()).getResultList();
		return new PageImpl<>(content, pageable, total);
	}

	private static Predicate[] predicates(CriteriaBuilder cb, AbstractQuery<?> query, Root<Post> post, FeedFilter filter) {
		List<Predicate> where = new ArrayList<>();
		where.add(cb.equal(post.get("cohortId"), filter.cohortId()));
		where.add(cb.isFalse(post.get("deleted")));
		if (!filter.seesHidden()) {
			where.add(cb.or(cb.isFalse(post.get("hidden")), cb.equal(post.get("authorId"), filter.viewerId())));
		}
		if (filter.forumId() != null) {
			where.add(cb.equal(post.get("forumId"), filter.forumId()));
		}
		if (filter.tagId() != null) {
			Subquery<Integer> tagged = query.subquery(Integer.class);
			Root<PostTag> postTag = tagged.from(PostTag.class);
			tagged.select(cb.literal(1)).where(cb.equal(postTag.get("postId"), post.get("id")),
					cb.equal(postTag.get("tagId"), filter.tagId()));
			where.add(cb.exists(tagged));
		}
		if (filter.tab() == FeedTab.UNANSWERED) {
			where.add(cb.equal(post.get("answersCount"), 0));
		}
		return where.toArray(Predicate[]::new);
	}

	/** Todos terminan en el id: dos publicaciones nunca empatan y las páginas no se pisan. */
	private static List<Order> order(CriteriaBuilder cb, Root<Post> post, FeedTab tab) {
		List<Order> order = new ArrayList<>();
		if (tab == FeedTab.POPULAR) {
			order.add(cb.desc(post.get("score")));
		}
		order.add(cb.desc(post.get("lastActivityAt")));
		order.add(cb.desc(post.get("id")));
		return order;
	}
}
