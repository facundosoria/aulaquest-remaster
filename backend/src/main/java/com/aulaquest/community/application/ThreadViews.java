package com.aulaquest.community.application;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.aulaquest.community.application.ThreadDetails.AnswerDetails;
import com.aulaquest.community.application.ThreadDetails.AuthorDetails;
import com.aulaquest.community.application.ThreadDetails.CommentDetails;
import com.aulaquest.community.application.ThreadDetails.PostDetails;
import com.aulaquest.community.application.ThreadDetails.PostSummaryDetails;
import com.aulaquest.community.domain.Answer;
import com.aulaquest.community.domain.Comment;
import com.aulaquest.community.domain.CommunityStanding;
import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.PostTag;
import com.aulaquest.community.domain.Tag;
import com.aulaquest.community.domain.TargetType;
import com.aulaquest.community.domain.Vote;
import com.aulaquest.community.domain.port.Comments;
import com.aulaquest.community.domain.port.PostTags;
import com.aulaquest.community.domain.port.Tags;
import com.aulaquest.community.domain.port.Votes;
import com.aulaquest.community.domain.rules.CommunityMarkdown;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.AccountSummary;
import org.springframework.stereotype.Component;

/**
 * Arma lo que se devuelve de un hilo: los nombres de los autores salen de {@code identity} con una sola consulta por
 * página, las etiquetas y los votos de quien mira con otra, y el HTML de cada texto de {@code CommunityMarkdown}.
 * Lo borrado y lo oculto que quien mira no ve ya no está: lo filtra cada servicio con
 * {@link CommunityStanding#canSee}.
 */
@Component
class ThreadViews {

	private final AccountDirectory accounts;
	private final PostTags postTags;
	private final Tags tags;
	private final Comments comments;
	private final Votes votes;

	ThreadViews(AccountDirectory accounts, PostTags postTags, Tags tags, Comments comments, Votes votes) {
		this.accounts = accounts;
		this.postTags = postTags;
		this.tags = tags;
		this.comments = comments;
		this.votes = votes;
	}

	/** Las filas del listado, en el orden que vienen. */
	List<PostSummaryDetails> summaries(List<Post> posts) {
		if (posts.isEmpty()) {
			return List.of();
		}
		Map<UUID, AuthorDetails> authors = authors(posts.stream().map(Post::authorId).toList());
		Map<UUID, List<String>> tagNames = tagNames(posts.stream().map(Post::id).toList());
		return posts.stream()
				.map(post -> new PostSummaryDetails(post.id(), post.forumId(), post.title(),
						CommunityMarkdown.excerpt(post.body()), tagNames.getOrDefault(post.id(), List.of()),
						authors.get(post.authorId()), post.status(), post.score(), post.answersCount(),
						post.acceptedAnswerId() != null, post.validated(), post.hidden(), post.createdAt(),
						post.lastActivityAt()))
				.toList();
	}

	/** Una publicación con sus comentarios a la vista de quien mira. */
	PostDetails post(Post post, CommunityStanding standing, UUID viewerId) {
		List<Comment> visible = comments.findByPostIdAndAnswerIdIsNullAndDeletedFalseOrderByCreatedAtAscIdAsc(post.id())
				.stream().filter(comment -> standing.canSee(viewerId, comment.authorId(), comment.hidden(), false)).toList();
		Set<UUID> people = new HashSet<>();
		people.add(post.authorId());
		visible.forEach(comment -> people.add(comment.authorId()));
		Map<UUID, AuthorDetails> authors = authors(people);
		int myVote = votes.findByTargetTypeAndTargetIdAndVoterId(TargetType.POST, post.id(), viewerId).map(Vote::value)
				.orElse(0);
		return new PostDetails(post.id(), post.cohortId(), post.forumId(), post.title(), post.body(),
				CommunityMarkdown.toHtml(post.body()), tagNames(List.of(post.id())).getOrDefault(post.id(), List.of()),
				authors.get(post.authorId()), post.status(), post.hidden(), post.validated(), post.acceptedAnswerId(),
				post.score(), myVote, post.answersCount(), post.commentsCount(), post.createdAt(), post.updatedAt(),
				post.lastActivityAt(), visible.stream().map(comment -> comment(comment, authors)).toList());
	}

	/** Las respuestas de una publicación (ya filtradas y en su orden) con sus comentarios a la vista. */
	List<AnswerDetails> answers(List<Answer> answers, Post post, CommunityStanding standing, UUID viewerId) {
		if (answers.isEmpty()) {
			return List.of();
		}
		List<UUID> ids = answers.stream().map(Answer::id).toList();
		List<Comment> visible = comments.findByAnswerIdInAndDeletedFalseOrderByCreatedAtAscIdAsc(ids).stream()
				.filter(comment -> standing.canSee(viewerId, comment.authorId(), comment.hidden(), false)).toList();
		Set<UUID> people = new HashSet<>();
		answers.forEach(answer -> people.add(answer.authorId()));
		visible.forEach(comment -> people.add(comment.authorId()));
		Map<UUID, AuthorDetails> authors = authors(people);
		Map<UUID, Integer> myVotes = new HashMap<>();
		votes.findByTargetTypeAndTargetIdInAndVoterId(TargetType.ANSWER, ids, viewerId)
				.forEach(vote -> myVotes.put(vote.targetId(), vote.value()));
		return answers.stream()
				.map(answer -> new AnswerDetails(answer.id(), answer.postId(), authors.get(answer.authorId()), answer.body(),
						CommunityMarkdown.toHtml(answer.body()), answer.hidden(), answer.validated(),
						answer.id().equals(post.acceptedAnswerId()), answer.score(), myVotes.getOrDefault(answer.id(), 0),
						answer.commentsCount(), answer.createdAt(), answer.updatedAt(),
						visible.stream().filter(comment -> answer.id().equals(comment.answerId()))
								.map(comment -> comment(comment, authors)).toList()))
				.toList();
	}

	/** Una respuesta sola (recién escrita o editada), con sus comentarios a la vista. */
	AnswerDetails answer(Answer answer, Post post, CommunityStanding standing, UUID viewerId) {
		return answers(List.of(answer), post, standing, viewerId).get(0);
	}

	CommentDetails comment(Comment comment) {
		return comment(comment, authors(List.of(comment.authorId())));
	}

	private static CommentDetails comment(Comment comment, Map<UUID, AuthorDetails> authors) {
		return new CommentDetails(comment.id(), comment.postId(), comment.answerId(), authors.get(comment.authorId()),
				comment.body(), CommunityMarkdown.toHtml(comment.body()), comment.hidden(), comment.createdAt(),
				comment.updatedAt());
	}

	/** Los nombres de esas cuentas: una consulta; la que ya no está queda sin nombre. */
	Map<UUID, AuthorDetails> authors(Collection<UUID> ids) {
		Set<UUID> distinct = new HashSet<>(ids);
		Map<UUID, AuthorDetails> found = new HashMap<>();
		for (AccountSummary account : accounts.findAll(distinct)) {
			found.put(account.id(), new AuthorDetails(account.id(), account.firstNames(), account.lastNames()));
		}
		for (UUID id : distinct) {
			found.putIfAbsent(id, new AuthorDetails(id, null, null));
		}
		return found;
	}

	/** Las etiquetas de cada publicación, por nombre. */
	private Map<UUID, List<String>> tagNames(Collection<UUID> postIds) {
		List<PostTag> links = postTags.findByPostIdIn(postIds);
		if (links.isEmpty()) {
			return Map.of();
		}
		Map<UUID, String> names = new HashMap<>();
		for (Tag tag : tags.findByIdIn(links.stream().map(PostTag::tagId).collect(Collectors.toSet()))) {
			names.put(tag.id(), tag.name());
		}
		Map<UUID, List<String>> byPost = new HashMap<>();
		for (PostTag link : links) {
			byPost.computeIfAbsent(link.postId(), id -> new ArrayList<>()).add(names.get(link.tagId()));
		}
		byPost.values().forEach(list -> list.sort(Comparator.naturalOrder()));
		return byPost;
	}
}
