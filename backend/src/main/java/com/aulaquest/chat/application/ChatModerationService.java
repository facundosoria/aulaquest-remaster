package com.aulaquest.chat.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.chat.domain.Message;
import com.aulaquest.chat.domain.ModerationAction;
import com.aulaquest.chat.domain.ModerationKind;
import com.aulaquest.chat.domain.Report;
import com.aulaquest.chat.domain.ReportReason;
import com.aulaquest.chat.domain.ReportStatus;
import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.port.Messages;
import com.aulaquest.chat.domain.port.ModerationActions;
import com.aulaquest.chat.domain.port.Reports;
import com.aulaquest.chat.domain.port.Rooms;
import com.aulaquest.chat.domain.port.RowLocks;
import com.aulaquest.chat.domain.rules.ChatAccessRules.Access;
import com.aulaquest.chat.domain.rules.ChatLimits;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La moderación de la sala de una cohorte: reportar un mensaje, ver los reportes, resolverlos o descartarlos, y
 * ocultar o restaurar un mensaje, y ver el registro de lo hecho. Solo la sala de la cohorte: un mensaje de un directo no se reporta ni se modera, es
 * 404 para todos (la defensa del directo es el bloqueo).
 *
 * <p>Quién modera lo decide {@link ChatAccess} (el gestor y el docente de la cohorte, no el de solo lectura, y el
 * administrador de la organización aunque no tenga papel); además hay que tener el permiso
 * {@code chat.moderation.write}. Reportar lo hace cualquier miembro de la sala sobre un mensaje ajeno. Moderar una
 * cohorte archivada se puede: la sala queda de solo lectura para escribir, no para el personal que limpia su historial
 * ni para cerrar los reportes que quedaron pendientes.
 *
 * <p><b>Filas que bloquean:</b>
 * <ul>
 *   <li>Ocultar y restaurar: el mensaje ({@code chat_message} {@code FOR UPDATE}, releído). Dos moderadores a la vez
 *       dejan un solo cambio y un solo registro; ocultar uno ya oculto (o restaurar uno visible) no cambia nada ni
 *       agrega registro.</li>
 *   <li>Resolver o descartar: el reporte ({@code chat_report} {@code FOR UPDATE}, releído). Dos a la vez cierran uno:
 *       el segundo es 409.</li>
 *   <li>Reportar: ninguna; el único de reportes pendientes por miembro y mensaje decide (el segundo a la vez es 409).</li>
 * </ul>
 * La hora se toma después del bloqueo. No se vuelve a confirmar el papel de quien modera después de bloquear: lo que
 * se escribe (la marca de oculto, el cierre del reporte) no depende de él.
 */
@Service
public class ChatModerationService {

	private final Messages messages;
	private final Rooms rooms;
	private final Reports reports;
	private final ModerationActions actions;
	private final RowLocks locks;
	private final ChatAccess access;
	private final MessageViews views;
	private final ChatNames names;
	private final Clock clock;
	private final TransactionTemplate transaction;
	private final TransactionTemplate readOnly;

	public ChatModerationService(Messages messages, Rooms rooms, Reports reports, ModerationActions actions, RowLocks locks,
			ChatAccess access, MessageViews views, ChatNames names, Clock clock, PlatformTransactionManager transactions) {
		this.messages = messages;
		this.rooms = rooms;
		this.reports = reports;
		this.actions = actions;
		this.locks = locks;
		this.access = access;
		this.views = views;
		this.names = names;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactions);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
	}

	/**
	 * Reporta un mensaje ajeno de la sala de la cohorte. {@code OTHER} sin comentario es 400; uno propio, o repetir un
	 * reporte que sigue pendiente, es 409; un mensaje que no existe o es de un directo, 404; quien no es miembro de la
	 * sala, 403.
	 */
	public ReportDetails report(AuthenticatedUser user, UUID messageId, ReportReason reason, String rawComment) {
		if (reason == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta el motivo del reporte.");
		}
		String comment = ChatLimits.comment(rawComment);
		return transaction.execute(status -> {
			Message message = messageOf(messageId);
			ChatAccess.Resolved resolved = access.resolve(message.roomId(), user);
			if (!resolved.access().isMember()) {
				throw ChatAccess.forbidden();
			}
			if (message.isBy(user.accountId())) {
				throw new ProblemException(ProblemType.CONFLICT, "No se puede reportar un mensaje propio.");
			}
			if (reports.existsByReporterIdAndMessageIdAndStatus(user.accountId(), messageId, ReportStatus.PENDING)) {
				throw alreadyReported();
			}
			Report saved;
			try {
				saved = reports.saveAndFlush(new Report(resolved.room().id(), resolved.room().cohortId(), messageId,
						user.accountId(), reason, comment, clock.instant()));
			}
			catch (DataIntegrityViolationException reportedAtTheSameTime) {
				if (!UniqueKeys.violated(reportedAtTheSameTime, "chat_report_pending_key")) {
					throw reportedAtTheSameTime;
				}
				throw alreadyReported();
			}
			return details(List.of(saved), user, false).get(0);
		});
	}

	/**
	 * Los reportes de la cohorte en ese estado (por defecto los pendientes), el más nuevo primero, con el mensaje entero.
	 * 403 si no modera la cohorte.
	 */
	public PageResponse<ReportDetails> reports(AuthenticatedUser user, UUID cohortId, ReportStatus status, int page,
			int size) {
		var pageable = Pages.request(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
		ReportStatus wanted = status == null ? ReportStatus.PENDING : status;
		return readOnly.execute(txStatus -> {
			requireModerator(access.cohortAccess(cohortId, user));
			Page<Report> found = reports.findByCohortIdAndStatus(cohortId, wanted, pageable);
			List<ReportDetails> items = details(found.getContent(), user, true);
			return new PageResponse<>(items, found.getNumber(), found.getSize(), found.getTotalElements());
		});
	}

	/**
	 * El registro de moderación de la sala de la cohorte, lo más nuevo primero. Lo ve quien ve los reportes: 403 si no
	 * modera la cohorte.
	 */
	public PageResponse<ModerationActionDetails> history(AuthenticatedUser user, UUID cohortId, int page, int size) {
		var pageable = Pages.request(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
		return readOnly.execute(txStatus -> {
			requireModerator(access.cohortAccess(cohortId, user));
			Room room = rooms.findByCohortId(cohortId).orElse(null);
			if (room == null) {
				return new PageResponse<>(List.of(), page, size, 0);
			}
			Page<ModerationAction> found = actions.findByRoomId(room.id(), pageable);
			return new PageResponse<>(history(found.getContent(), user), found.getNumber(), found.getSize(),
					found.getTotalElements());
		});
	}

	private List<ModerationActionDetails> history(List<ModerationAction> found, AuthenticatedUser user) {
		Map<UUID, Message> byId = new HashMap<>();
		messages.findByIdIn(found.stream().map(ModerationAction::messageId).distinct().toList())
				.forEach(m -> byId.put(m.id(), m));
		Set<UUID> people = new HashSet<>();
		found.forEach(action -> people.add(action.actorId()));
		byId.values().forEach(message -> people.add(message.authorId()));
		ChatNames.Lookup lookup = names.of(people);
		return found.stream().map(action -> {
			Message message = byId.get(action.messageId());
			// La sala no está en lo cifrado: un registro cuyo mensaje es de otra sala se movió en la base, y de él no se
			// muestra ni el mensaje (puede ser de otra cohorte o de un directo) ni el motivo.
			boolean moved = message == null || !message.roomId().equals(action.roomId());
			return new ModerationActionDetails(action.id(), action.action(), lookup.person(action.actorId()),
					moved ? null : views.of(List.of(message), user, true, lookup).get(0), action.reportId(),
					moved && action.reason() != null ? Message.UNAVAILABLE : action.reason(), action.createdAt());
		}).toList();
	}

	/** Cierra el reporte: {@code RESOLVED} o {@code DISMISSED}, con notas. Sin notas, 400; ya cerrado, 409. */
	public ReportDetails resolve(AuthenticatedUser user, UUID reportId, ReportStatus outcome, String rawNotes) {
		if (outcome == null || outcome == ReportStatus.PENDING) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El reporte se resuelve (RESOLVED) o se descarta (DISMISSED).");
		}
		String notes = ChatLimits.notes(rawNotes);
		Report found = readOnly.execute(txStatus -> {
			Report report = reports.findById(reportId).orElseThrow(ChatModerationService::reportNotFound);
			requireModerator(access.cohortAccess(report.cohortId(), user));
			return report;
		});
		return transaction.execute(txStatus -> {
			Report report = locks.lockReport(found.id()).orElseThrow(ChatModerationService::reportNotFound);
			Instant now = clock.instant();
			report.close(outcome, notes, user.accountId(), now);
			actions.save(new ModerationAction(report.roomId(), report.messageId(), report.id(),
					outcome == ReportStatus.RESOLVED ? ModerationKind.RESOLVE_REPORT : ModerationKind.DISMISS_REPORT, notes,
					user.accountId(), now));
			return details(List.of(report), user, true).get(0);
		});
	}

	/** Oculta el mensaje con un motivo. Ocultar uno ya oculto es 200 y no cambia nada. */
	public MessageDetails hide(AuthenticatedUser user, UUID messageId, String rawReason) {
		String reason = ChatLimits.reason(rawReason);
		return change(user, messageId, ModerationKind.HIDE, reason);
	}

	/** Restaura el mensaje. Restaurar uno visible es 200 y no cambia nada. */
	public MessageDetails restore(AuthenticatedUser user, UUID messageId) {
		return change(user, messageId, ModerationKind.RESTORE, null);
	}

	private MessageDetails change(AuthenticatedUser user, UUID messageId, ModerationKind kind, String reason) {
		readOnly.executeWithoutResult(txStatus -> {
			Message message = messageOf(messageId);
			requireModerator(access.resolve(message.roomId(), user).access());
		});
		return transaction.execute(txStatus -> {
			Message message = locks.lockMessage(messageId).orElseThrow(ChatModerationService::messageNotFound);
			boolean changed = kind == ModerationKind.HIDE ? message.hide() : message.restore();
			if (changed) {
				actions.save(new ModerationAction(message.roomId(), message.id(), null, kind, reason, user.accountId(),
						clock.instant()));
			}
			return views.of(List.of(message), user, true).get(0);
		});
	}

	/** El mensaje de una sala de cohorte; uno que no existe o es de un directo es 404 para cualquiera. */
	private Message messageOf(UUID messageId) {
		Message message = messageId == null ? null : messages.findById(messageId).orElse(null);
		if (message == null) {
			throw messageNotFound();
		}
		Room room = rooms.findById(message.roomId()).orElse(null);
		if (room == null || !room.isCohort()) {
			throw messageNotFound();
		}
		return message;
	}

	private static void requireModerator(Access allowed) {
		if (!allowed.canModerate()) {
			throw new ProblemException(ProblemType.FORBIDDEN, "No puede moderar esta sala.");
		}
	}

	/** El reporte con el mensaje, para todos los reportes con una consulta de mensajes y una de nombres. */
	private List<ReportDetails> details(List<Report> found, AuthenticatedUser user, boolean moderator) {
		Map<UUID, Message> byId = new HashMap<>();
		messages.findByIdIn(found.stream().map(Report::messageId).toList()).forEach(m -> byId.put(m.id(), m));
		Set<UUID> people = new HashSet<>();
		for (Report report : found) {
			people.add(report.reporterId());
			if (report.resolvedBy() != null) {
				people.add(report.resolvedBy());
			}
			Message message = byId.get(report.messageId());
			if (message != null) {
				people.add(message.authorId());
			}
		}
		ChatNames.Lookup lookup = names.of(people);
		List<ReportDetails> details = new ArrayList<>();
		for (Report report : found) {
			Message message = byId.get(report.messageId());
			details.add(new ReportDetails(report.id(), report.roomId(), report.cohortId(), report.status(), report.reason(),
					report.comment(), lookup.person(report.reporterId()),
					message == null ? null : views.of(List.of(message), user, moderator, lookup).get(0),
					report.resolutionNotes(), report.resolvedBy() == null ? null : lookup.person(report.resolvedBy()),
					report.resolvedAt(), report.createdAt()));
		}
		return details;
	}

	private static ProblemException alreadyReported() {
		return new ProblemException(ProblemType.CONFLICT, "Ya reportó este mensaje y el reporte sigue pendiente.");
	}

	private static ProblemException messageNotFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe ese mensaje.");
	}

	private static ProblemException reportNotFound() {
		return new ProblemException(ProblemType.NOT_FOUND, "No existe ese reporte.");
	}
}
