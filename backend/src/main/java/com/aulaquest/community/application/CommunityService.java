package com.aulaquest.community.application;

import java.util.UUID;

import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** La comunidad de una cohorte: quién es quien pregunta en ella y qué puede hacer. */
@Service
public class CommunityService {

	private final CommunityAccess access;
	private final TransactionTemplate readOnly;

	public CommunityService(CommunityAccess access, PlatformTransactionManager transactions) {
		this.access = access;
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
	}

	/** 404 si la cohorte no tiene comunidad (no existe, es de otra organización, está en borrador o dada de baja); 403 si no es de ella. */
	public CommunityDetails get(AuthenticatedUser user, UUID cohortId) {
		return readOnly.execute(status -> {
			CommunityAccess.Resolved resolved = access.resolve(cohortId, user);
			return CommunityDetails.of(resolved.cohort(), resolved.standing());
		});
	}
}
