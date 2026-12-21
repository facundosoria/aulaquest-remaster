package com.aulaquest.community.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.community.application.ThreadDetails.VoteDetails;
import com.aulaquest.community.domain.Answer;
import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.TargetType;
import com.aulaquest.community.domain.Vote;
import com.aulaquest.community.domain.port.Answers;
import com.aulaquest.community.domain.port.Posts;
import com.aulaquest.community.domain.port.Votes;
import com.aulaquest.community.domain.rules.VoteRules;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Los votos sobre publicaciones y respuestas: +1 o -1, uno por persona; repetir el voto lo retira y votar al revés lo
 * invierte ({@link VoteRules}). Lo votado se toma para actualizar, se lee el voto que había y se cambian el voto y
 * el puntaje en la misma transacción: dos votos a la vez sobre lo mismo se ordenan y ninguno se pierde. El único
 * (tipo, cosa, votante) de la base es la red de seguridad, no el camino.
 */
@Service
public class VoteService {

	private final Posts posts;
	private final Answers answers;
	private final Votes votes;
	private final ContentLocks locks;
	private final CommunityAccess access;
	private final TransactionTemplate transaction;
	private final Clock clock;

	public VoteService(Posts posts, Answers answers, Votes votes, ContentLocks locks, CommunityAccess access,
			PlatformTransactionManager transactions, Clock clock) {
		this.posts = posts;
		this.answers = answers;
		this.votes = votes;
		this.locks = locks;
		this.access = access;
		this.transaction = new TransactionTemplate(transactions);
		this.clock = clock;
	}

	/** Vota una publicación ajena que no está bloqueada. {@code value}: {@code 1} o {@code -1}, si no es 400. */
	public VoteDetails voteOnPost(AuthenticatedUser user, UUID postId, Integer value) {
		int requested = VoteRules.value(value);
		return transaction.execute(status -> {
			ContentLocks.Locked locked = locks.post(postId);
			Post post = locked.post();
			CommunityAccess.Resolved resolved = access.resolveForWrite(post.cohortId(), user);
			ThreadGuards.requireCanPost(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			VoteRules.requireNotOwn(post.authorId(), user.accountId());
			ThreadGuards.requireWritableIn(resolved, locked.forum());
			requireAcceptsVotes(post);
			VoteRules.Transition change = change(TargetType.POST, post.id(), user.accountId(), requested);
			post.addScore(change.scoreDelta());
			posts.saveAndFlush(post);
			return new VoteDetails(post.score(), change.myVote());
		});
	}

	/** Vota una respuesta ajena de una publicación que no está bloqueada. */
	public VoteDetails voteOnAnswer(AuthenticatedUser user, UUID answerId, Integer value) {
		int requested = VoteRules.value(value);
		return transaction.execute(status -> {
			ContentLocks.Locked locked = locks.answer(answerId, false);
			Post post = locked.post();
			Answer answer = locked.answer();
			CommunityAccess.Resolved resolved = access.resolveForWrite(post.cohortId(), user);
			ThreadGuards.requireCanPost(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), answer);
			VoteRules.requireNotOwn(answer.authorId(), user.accountId());
			ThreadGuards.requireWritableIn(resolved, locked.forum());
			requireAcceptsVotes(post);
			VoteRules.Transition change = change(TargetType.ANSWER, answer.id(), user.accountId(), requested);
			answer.addScore(change.scoreDelta());
			answers.saveAndFlush(answer);
			return new VoteDetails(answer.score(), change.myVote());
		});
	}

	/** Cambia la fila del voto: la crea, la invierte o la borra, según el que había. Quien llama tiene lo votado bloqueado. */
	private VoteRules.Transition change(TargetType type, UUID targetId, UUID voterId, int requested) {
		Optional<Vote> existing = votes.findByTargetTypeAndTargetIdAndVoterId(type, targetId, voterId);
		VoteRules.Transition change = VoteRules.apply(existing.map(Vote::value).orElse(0), requested);
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		if (change.removes()) {
			existing.ifPresent(votes::delete);
		} else if (existing.isPresent()) {
			existing.get().change(change.myVote());
			votes.saveAndFlush(existing.get());
		} else {
			votes.saveAndFlush(new Vote(type, targetId, voterId, change.myVote(), now));
		}
		return change;
	}

	private static void requireAcceptsVotes(Post post) {
		if (!post.acceptsCommentsAndVotes()) {
			throw ThreadGuards.notOpen(post, "La publicación está bloqueada: no recibe votos.");
		}
	}
}
