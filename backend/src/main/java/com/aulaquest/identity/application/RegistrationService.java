package com.aulaquest.identity.application;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicLong;

import com.aulaquest.identity.domain.AttemptLimit;
import com.aulaquest.identity.domain.Organization;
import com.aulaquest.identity.domain.port.Organizations;
import com.aulaquest.identity.spi.StudentRegistrationSource;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * El pedido de acceso con el código de un curso. Se contesta antes de mirar el código o el correo: lo que se busca
 * va a una cola en memoria que atiende un solo hilo, así ni la respuesta ni lo que tarda dicen quién está en una
 * lista. Lo que no entra en la cola, o lo que estaba cuando la aplicación se cortó, la persona lo pide otra vez.
 */
@Service
public class RegistrationService {

	/** El {@code Executor} de la cola. */
	public static final String QUEUE = "registrationQueue";
	/** Cuántos pedidos pueden esperar. */
	public static final int QUEUE_SIZE = 200;
	private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);

	private final Organizations organizations;
	private final AttemptGuard attempts;
	private final StudentRegistrationSource source;
	private final ExecutorService queue;
	private final AtomicLong dropped = new AtomicLong();

	public RegistrationService(Organizations organizations, AttemptGuard attempts, StudentRegistrationSource source,
			@Qualifier(QUEUE) ExecutorService queue) {
		this.organizations = organizations;
		this.attempts = attempts;
		this.source = source;
		this.queue = queue;
	}

	public void request(String organizationSlug, String invitationCode, String email) {
		Organization organization = organizations.findBySlug(organizationSlug.strip().toLowerCase(Locale.ROOT))
				.filter(Organization::isActive)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa organización."));
		// Se cuenta para todos igual, esté o no en una lista.
		attempts.attempt(organization.id(), AttemptLimit.REGISTRATION, email);
		String normalizedEmail = email.strip().toLowerCase(Locale.ROOT);
		try {
			queue.execute(() -> process(organization, invitationCode, normalizedEmail));
		} catch (RejectedExecutionException e) {
			log.warn("La cola de registro está llena: {} pedidos descartados desde que arrancó.",
					dropped.incrementAndGet());
		}
	}

	private void process(Organization organization, String invitationCode, String email) {
		try {
			TenantScope.run(organization.id(), () -> source.request(invitationCode, email));
		} catch (RuntimeException e) {
			// Sin el mensaje del error: puede traer el correo.
			log.warn("No se pudo atender un pedido de registro ({}).", e.getClass().getSimpleName());
		}
	}
}
