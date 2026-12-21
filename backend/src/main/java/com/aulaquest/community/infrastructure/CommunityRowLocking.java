package com.aulaquest.community.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.domain.Answer;
import com.aulaquest.community.domain.Comment;
import com.aulaquest.community.domain.Forum;
import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.Report;
import com.aulaquest.community.domain.port.RowLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

/**
 * Bloquea con la consulta del repositorio (que filtra por organización) y después relee la fila: si ya estaba
 * cargada en la transacción, Hibernate devuelve esa instancia con lo que tenía antes de esperar el bloqueo, y
 * {@code refresh} la pisa con lo que hay en la base. Como {@code market.MarketRowLocking}.
 */
@Component
class CommunityRowLocking implements RowLocks {

	private final CommunityPostRepository posts;
	private final CommunityAnswerRepository answers;
	private final CommunityForumRepository forums;
	private final CommunityCommentRepository comments;
	private final CommunityReportRepository reports;
	private final EntityManager entityManager;

	CommunityRowLocking(CommunityPostRepository posts, CommunityAnswerRepository answers,
			CommunityForumRepository forums, CommunityCommentRepository comments, CommunityReportRepository reports,
			EntityManager entityManager) {
		this.posts = posts;
		this.answers = answers;
		this.forums = forums;
		this.comments = comments;
		this.reports = reports;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<Post> lockPost(UUID postId) {
		return posts.findForUpdateById(postId).map(this::reread);
	}

	@Override
	public Optional<Comment> lockComment(UUID commentId) {
		return comments.findForUpdateById(commentId).map(this::reread);
	}

	@Override
	public Optional<Post> lockPostShared(UUID postId) {
		return posts.findSharedById(postId).map(this::reread);
	}

	@Override
	public Optional<Forum> lockForumShared(UUID forumId) {
		return forums.findSharedById(forumId).map(this::reread);
	}

	@Override
	public Optional<Forum> lockForum(UUID forumId) {
		return forums.findForUpdateById(forumId).map(this::reread);
	}

	@Override
	public List<Forum> lockForumsOf(UUID cohortId) {
		List<Forum> locked = forums.findForUpdateByCohortIdOrderByIdAsc(cohortId);
		locked.forEach(this::reread);
		return locked;
	}

	@Override
	public Optional<Answer> lockAnswer(UUID answerId) {
		return answers.findForUpdateById(answerId).map(this::reread);
	}

	@Override
	public Optional<LockedReports> lockReports(UUID reportId) {
		// Lo que se pide primero sin bloqueo solo da qué cosa se reportó, que no cambia.
		Report requested = reports.findById(reportId).orElse(null);
		if (requested == null) {
			return Optional.empty();
		}
		List<Report> pending = reports.findPendingForUpdate(requested.targetType(), requested.targetId());
		pending.forEach(this::reread);
		if (pending.stream().noneMatch(report -> report.id().equals(reportId))) {
			// Ya estaba resuelto, o se resolvió mientras se esperaba: la instancia cargada puede decir "pendiente".
			reread(requested);
		}
		return Optional.of(new LockedReports(requested,
				pending.stream().filter(report -> !report.id().equals(reportId)).toList()));
	}

	private <T> T reread(T locked) {
		entityManager.refresh(locked);
		return locked;
	}
}
