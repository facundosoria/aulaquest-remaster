package com.aulaquest.community.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.community.application.ModerationDetails.ReportResult;
import com.aulaquest.community.application.ThreadDetails.AuthorDetails;
import com.aulaquest.community.domain.Answer;
import com.aulaquest.community.domain.Comment;
import com.aulaquest.community.domain.CommunityStanding;
import com.aulaquest.community.domain.Post;
import com.aulaquest.community.domain.Report;
import com.aulaquest.community.domain.ReportReason;
import com.aulaquest.community.domain.ReportStatus;
import com.aulaquest.community.domain.TargetType;
import com.aulaquest.community.domain.port.Answers;
import com.aulaquest.community.domain.port.Comments;
import com.aulaquest.community.domain.port.Posts;
import com.aulaquest.community.domain.port.Reports;
import com.aulaquest.community.domain.port.RowLocks;
import com.aulaquest.community.domain.port.RowLocks.LockedReports;
import com.aulaquest.community.domain.rules.CommunityMarkdown;
import com.aulaquest.community.domain.rules.ContentLimits;
import com.aulaquest.community.spi.event.ContentType;
import com.aulaquest.community.spi.event.ReportCreated;
import com.aulaquest.community.spi.event.ReportOutcome;
import com.aulaquest.community.spi.event.ReportResolved;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Los reportes: cualquier miembro reporta una publicación, una respuesta o un comentario que puede abrir; quien
 * modera los lista y los resuelve o los descarta.
 *
 * <p>Reglas del viejo, copiadas enteras ({@code ReportService.java:123-153}, {@code ReportModerationService.java}):
 * reportar algo que quien reporta no puede abrir es 404 y no confirma que existe; en una cohorte archivada es 409;
 * {@code OTHER} pide descripción; un miembro no tiene dos reportes pendientes sobre lo mismo (409, con el único
 * parcial de la base como garantía); resolver pide notas y un reporte que ya no está pendiente es 409
 * ({@code :299-306}); y resolver uno cierra con el mismo resultado y las mismas notas los demás pendientes sobre lo
 * mismo ({@code :385-400}), cada uno con su evento. Lo que cambia: reportar lo propio no se frena, como en el viejo,
 * y un foro archivado no frena ni reportar ni resolver (el viejo tampoco lo miraba).
 *
 * <p>Reportar no bloquea filas de lo reportado: no decide con nada compartido, y el único parcial resuelve la
 * carrera de dos reportes iguales. La hora se toma después de {@code CommunityAccess.resolveForWrite}, que toma
 * la cohorte para compartir. Resolver bloquea el reporte y los demás pendientes sobre lo mismo, juntos y en el orden
 * de su id ({@link RowLocks#lockReports}), y decide con lo releído.
 */
@Service
public class ReportService {

	private final Posts posts;
	private final Answers answers;
	private final Comments comments;
	private final Reports reports;
	private final RowLocks rowLocks;
	private final CommunityAccess access;
	private final ThreadViews views;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;
	private final TransactionTemplate readOnly;
	private final Clock clock;

	public ReportService(Posts posts, Answers answers, Comments comments, Reports reports, RowLocks rowLocks,
			CommunityAccess access, ThreadViews views, ApplicationEventPublisher events,
			PlatformTransactionManager transactions, Clock clock) {
		this.posts = posts;
		this.answers = answers;
		this.comments = comments;
		this.reports = reports;
		this.rowLocks = rowLocks;
		this.access = access;
		this.views = views;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
		this.clock = clock;
	}

	/** Reporta algo que quien reporta puede abrir. 201 con el reporte pendiente; 409 si ya tenía uno pendiente. */
	public ReportResult report(AuthenticatedUser user, TargetType type, UUID targetId, ReportReason reason,
			String rawDescription) {
		if (reason == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta el motivo del reporte.");
		}
		String description = ContentLimits.reportDescription(rawDescription);
		if (reason == ReportReason.OTHER && description == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Con el motivo OTHER hay que describirlo.");
		}
		return transaction.execute(status -> {
			Answer answer = null;
			Comment comment = null;
			Post post;
			switch (type) {
				case POST -> post = posts.findById(targetId).orElseThrow(ThreadGuards::postNotFound);
				case ANSWER -> {
					answer = answers.findById(targetId).orElseThrow(ThreadGuards::answerNotFound);
					post = posts.findById(answer.postId()).orElseThrow(ThreadGuards::postNotFound);
				}
				default -> {
					comment = comments.findById(targetId).orElseThrow(ThreadGuards::commentNotFound);
					post = posts.findById(comment.postId()).orElseThrow(ThreadGuards::postNotFound);
					if (comment.isOnAnswer()) {
						answer = answers.findById(comment.answerId()).orElseThrow(ThreadGuards::commentNotFound);
					}
				}
			}
			CommunityAccess.Resolved resolved = access.resolveForWrite(post.cohortId(), user);
			ThreadGuards.requireCanPost(resolved.standing());
			ThreadGuards.requireVisible(resolved.standing(), user.accountId(), post);
			if (answer != null) {
				ThreadGuards.requireVisible(resolved.standing(), user.accountId(), answer);
			}
			if (comment != null) {
				ThreadGuards.requireVisible(resolved.standing(), user.accountId(), comment);
			}
			CommunityAccess.requireWritable(resolved.standing());
			Instant now = now();
			if (reports.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(user.accountId(), type, targetId,
					ReportStatus.PENDING)) {
				throw alreadyReported();
			}
			Report report;
			try {
				report = reports.saveAndFlush(new Report(post.cohortId(), post.id(), type, targetId, user.accountId(), reason,
						description, now));
			}
			catch (DataIntegrityViolationException exception) {
				if (UniqueKeys.violated(exception, Report.PENDING_CONSTRAINT)) {
					throw alreadyReported();
				}
				throw exception;
			}
			events.publishEvent(new ReportCreated(user.organizationId(), post.cohortId(), post.id(), post.title(),
					report.id(), ContentType.valueOf(type.name()), targetId, user.accountId(), now));
			return view(List.of(report)).get(0);
		});
	}

	/** Los reportes de la cohorte con ese estado (pendientes si no se dice), los últimos primero. Solo quien modera. */
	public Page<ReportResult> list(AuthenticatedUser user, UUID cohortId, ReportStatus status, int page, int size) {
		ReportStatus wanted = status == null ? ReportStatus.PENDING : status;
		Pageable pageable = Pages.request(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
		return readOnly.execute(txStatus -> {
			CommunityAccess.Resolved resolved = access.resolve(cohortId, user);
			ThreadGuards.requireCanRead(resolved.standing());
			if (!resolved.standing().canModerate()) {
				throw CommunityAccess.forbidden();
			}
			Page<Report> found = reports.findByCohortIdAndStatus(cohortId, wanted, pageable);
			return new PageImpl<>(view(found.getContent()), pageable,
					found.getTotalElements());
		});
	}

	/**
	 * Resuelve o descarta un reporte pendiente con notas (1 a 500). Los demás reportes pendientes sobre lo mismo se
	 * cierran con el mismo resultado y las mismas notas. Un reporte que ya no está pendiente es 409.
	 */
	public ReportResult resolve(AuthenticatedUser user, UUID reportId, ReportStatus outcome, String rawNotes) {
		if (outcome == null || outcome == ReportStatus.PENDING) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Un reporte se resuelve (RESOLVED) o se descarta (DISMISSED).");
		}
		String notes = ContentLimits.notes(rawNotes);
		return transaction.execute(status -> {
			LockedReports locked = rowLocks.lockReports(reportId).orElseThrow(ReportService::notFound);
			Report report = locked.report();
			CommunityAccess.Resolved resolved = access.resolveForWrite(report.cohortId(), user);
			CommunityStanding standing = resolved.standing();
			ThreadGuards.requireCanPost(standing);
			if (!standing.canModerate()) {
				throw CommunityAccess.forbidden();
			}
			CommunityAccess.requireWritable(standing);
			Instant now = now();
			report.resolve(outcome, notes, user.accountId(), now);
			reports.saveAndFlush(report);
			List<Report> closed = new ArrayList<>();
			closed.add(report);
			for (Report other : locked.others()) {
				other.resolve(outcome, notes, user.accountId(), now);
				reports.saveAndFlush(other);
				closed.add(other);
			}
			Post post = posts.findById(report.postId()).orElseThrow(ThreadGuards::postNotFound);
			for (Report each : closed) {
				events.publishEvent(new ReportResolved(user.organizationId(), each.cohortId(), post.id(), post.title(),
						each.id(), each.reporterId(), ReportOutcome.valueOf(outcome.name()), user.accountId(), now));
			}
			return view(List.of(report)).get(0);
		});
	}

	/** Arma lo que se devuelve: quién reportó y resolvió, y un extracto de lo reportado. */
	private List<ReportResult> view(List<Report> found) {
		if (found.isEmpty()) {
			return List.of();
		}
		Set<UUID> postIds = new HashSet<>();
		Set<UUID> answerIds = new HashSet<>();
		Set<UUID> commentIds = new HashSet<>();
		Set<UUID> people = new HashSet<>();
		for (Report report : found) {
			people.add(report.reporterId());
			if (report.resolvedBy() != null) {
				people.add(report.resolvedBy());
			}
			switch (report.targetType()) {
				case POST -> postIds.add(report.targetId());
				case ANSWER -> answerIds.add(report.targetId());
				case COMMENT -> commentIds.add(report.targetId());
			}
		}
		Map<UUID, Target> targets = new HashMap<>();
		posts.findByIdIn(postIds).forEach(post -> targets.put(post.id(),
				new Target(CommunityMarkdown.excerpt(post.body()), post.hidden(), post.deleted())));
		answers.findByIdIn(answerIds).forEach(answer -> targets.put(answer.id(),
				new Target(CommunityMarkdown.excerpt(answer.body()), answer.hidden(), answer.deleted())));
		comments.findByIdIn(commentIds).forEach(comment -> targets.put(comment.id(),
				new Target(CommunityMarkdown.excerpt(comment.body()), comment.hidden(), comment.deleted())));
		Map<UUID, AuthorDetails> names = views.authors(people);
		return found.stream().map(report -> {
			Target target = targets.getOrDefault(report.targetId(), new Target("", false, true));
			return new ReportResult(report.id(), report.cohortId(), report.postId(), report.targetType(),
					report.targetId(), report.reason(), report.description(), report.status(),
					names.get(report.reporterId()), target.excerpt, target.hidden, target.deleted,
					report.resolutionNotes(), report.resolvedBy() == null ? null : names.get(report.resolvedBy()),
					report.resolvedAt(), report.createdAt());
		}).toList();
	}

	private static ProblemException notFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe ese reporte.");
	}

	private static ProblemException alreadyReported() {
		return new ProblemException(ProblemType.CONFLICT, "Ya reportó esto y el reporte sigue pendiente.");
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private record Target(String excerpt, boolean hidden, boolean deleted) {
	}
}
