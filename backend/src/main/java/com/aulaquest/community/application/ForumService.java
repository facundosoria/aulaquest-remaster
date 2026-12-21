package com.aulaquest.community.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.aulaquest.community.domain.Forum;
import com.aulaquest.community.domain.port.Forums;
import com.aulaquest.community.domain.port.RowLocks;
import com.aulaquest.community.domain.rules.ContentLimits;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Los foros de una cohorte: los arma el personal (gestor o docente de la cohorte, administrador y gestor de la
 * organización), los ve cualquier miembro. Hasta 50 por cohorte, archivados incluidos
 * ({@code services/community/src/main/java/ar/edu/utn/frc/tup/p4/community/forums/services/ForumService.java:36}
 * y {@code :111}); el foro 51 es 409 {@code community-limit}.
 *
 * <p>El tope se hace cumplir con el único (cohorte, lugar) del foro y no con un bloqueo: el viejo bloqueaba la fila
 * de su tabla de comunidades ({@code ForumService.java:108-111}), que acá no existe. Un foro nuevo toma como lugar
 * la cantidad que ya hay (los foros no se borran, así que los lugares son 0, 1, 2…); dos altas a la vez eligen el
 * mismo lugar, una choca contra el único, se deshace entera y vuelve a contar: con 50 ya creados, responde 409. El
 * orden que elige el personal es aparte ({@code displayOrder}).
 *
 * <p>Editar, ordenar y archivar guardan el foro entero: cada uno toma la fila para actualizar y la relee
 * ({@link RowLocks#lockForum}, {@link RowLocks#lockForumsOf}), después le pregunta a {@code courses} y recién ahí
 * toma la hora. Así un archivo que espera a quien escribe en el foro no lo pisa una edición o un orden que lo leyó
 * antes de que se archivara, ni al revés (como el viejo, que bloqueaba el foro: {@code ForumService.java:134-135} y
 * {@code :154-155}).
 */
@Service
public class ForumService {

	/** El único del lugar del foro en su cohorte, con el nombre que le da la migración. */
	static final String SLOT_CONSTRAINT = "community_forum_slot_key";
	/** Cada vuelta perdida es un foro más que otro creó, así que no pasan de los 50. */
	private static final int MAX_ATTEMPTS = Forum.MAX_PER_COHORT + 2;

	private final Forums forums;
	private final RowLocks locks;
	private final CommunityAccess access;
	private final TransactionTemplate transaction;
	private final TransactionTemplate readOnly;
	private final Clock clock;

	public ForumService(Forums forums, RowLocks locks, CommunityAccess access, PlatformTransactionManager transactions,
			Clock clock) {
		this.forums = forums;
		this.locks = locks;
		this.access = access;
		this.transaction = new TransactionTemplate(transactions);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
		this.clock = clock;
	}

	/** Los foros de la cohorte (hasta 50), en el orden que eligió el personal; los archivados también. */
	public List<ForumDetails> list(AuthenticatedUser user, UUID cohortId) {
		return readOnly.execute(status -> {
			CommunityAccess.Resolved resolved = access.resolve(cohortId, user);
			if (!resolved.standing().canRead()) {
				throw CommunityAccess.forbidden();
			}
			return forums.findByCohortIdOrderByDisplayOrderAscSlotAsc(cohortId).stream().map(ForumDetails::of).toList();
		});
	}

	/** Crea un foro al final de la lista. */
	public ForumDetails create(AuthenticatedUser user, UUID cohortId, ForumInput input) {
		for (int attempt = 1;; attempt++) {
			try {
				return transaction.execute(status -> createOnce(user, cohortId, input));
			} catch (DataIntegrityViolationException otherCreatedFirst) {
				if (!UniqueKeys.violated(otherCreatedFirst, SLOT_CONSTRAINT) || attempt >= MAX_ATTEMPTS) {
					throw otherCreatedFirst;
				}
			}
		}
	}

	private ForumDetails createOnce(AuthenticatedUser user, UUID cohortId, ForumInput input) {
		CommunityAccess.Resolved resolved = access.resolveForWrite(cohortId, user);
		requireManager(resolved);
		String title = ContentLimits.forumTitle(input.title());
		String description = ContentLimits.forumDescription(input.description());
		int slot = forums.countByCohortId(cohortId);
		if (slot >= Forum.MAX_PER_COHORT) {
			throw new ProblemException(ProblemType.COMMUNITY_LIMIT, "Una cohorte tiene como mucho " + Forum.MAX_PER_COHORT
					+ " foros.", Map.of("limit", Forum.MAX_PER_COHORT));
		}
		return ForumDetails.of(forums.saveAndFlush(new Forum(cohortId, slot, title, description, user.accountId(), now())));
	}

	/** Cambia el título o la descripción; lo que no viene queda como estaba, y una descripción vacía la saca. */
	public ForumDetails update(AuthenticatedUser user, UUID forumId, ForumInput input) {
		return transaction.execute(status -> {
			Forum forum = lock(forumId);
			requireManager(access.resolveForWrite(forum.cohortId(), user));
			String title = input.title() == null ? forum.title() : ContentLimits.forumTitle(input.title());
			String description = input.description() == null ? forum.description()
					: ContentLimits.forumDescription(input.description());
			forum.edit(title, description, now());
			return ForumDetails.of(forums.saveAndFlush(forum));
		});
	}

	/**
	 * Fija el orden: la lista nombra todos los foros de la cohorte, archivados incluidos, una sola vez (como el
	 * viejo, {@code ForumService.java:207-221}).
	 */
	public List<ForumDetails> reorder(AuthenticatedUser user, UUID cohortId, List<UUID> forumIds) {
		return transaction.execute(status -> {
			// Los foros primero y la cohorte después, en el orden de RowLocks; los de otra organización no se ven.
			List<Forum> locked = locks.lockForumsOf(cohortId);
			requireManager(access.resolveForWrite(cohortId, user));
			if (forumIds == null || forumIds.size() > Forum.MAX_PER_COHORT) {
				throw invalid("El orden nombra los foros de la cohorte, hasta " + Forum.MAX_PER_COHORT + ".");
			}
			if (new HashSet<>(forumIds).size() != forumIds.size()) {
				throw invalid("El orden nombra un foro dos veces.");
			}
			Map<UUID, Forum> existing = new LinkedHashMap<>();
			locked.forEach(forum -> existing.put(forum.id(), forum));
			Set<UUID> requested = new HashSet<>(forumIds);
			if (!existing.keySet().equals(requested)) {
				throw invalid("El orden tiene que nombrar todos los foros de la cohorte, y solo los de la cohorte.");
			}
			Instant now = now();
			for (int position = 0; position < forumIds.size(); position++) {
				existing.get(forumIds.get(position)).moveTo(position, now);
			}
			existing.values().forEach(forums::saveAndFlush);
			return forums.findByCohortIdOrderByDisplayOrderAscSlotAsc(cohortId).stream().map(ForumDetails::of).toList();
		});
	}

	/** Archiva el foro: no se escribe más en él y lo que tiene se sigue viendo. Archivar uno archivado no cambia nada. */
	public ForumDetails archive(AuthenticatedUser user, UUID forumId) {
		return transaction.execute(status -> {
			Forum forum = lock(forumId);
			requireManager(access.resolveForWrite(forum.cohortId(), user));
			forum.archive(now());
			return ForumDetails.of(forums.saveAndFlush(forum));
		});
	}

	/** El foro bloqueado para actualizar y releído: lo que se guarda es lo de después de esperar. */
	private Forum lock(UUID forumId) {
		return locks.lockForum(forumId).orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe ese foro."));
	}

	/** Arma foros quien modera y la cohorte admite escribir. */
	private static void requireManager(CommunityAccess.Resolved resolved) {
		if (!resolved.standing().canManageForums()) {
			throw CommunityAccess.forbidden();
		}
		CommunityAccess.requireWritable(resolved.standing());
	}

	private static ProblemException invalid(String detail) {
		return new ProblemException(ProblemType.VALIDATION_ERROR, detail);
	}

	/** En microsegundos, como lo guarda PostgreSQL. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}
}
