package com.aulaquest.practical.infrastructure.github;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;

import com.aulaquest.practical.domain.port.GitHostException;
import com.aulaquest.practical.domain.port.GitHostException.Reason;
import com.aulaquest.practical.domain.port.GitRepository;
import com.aulaquest.practical.infrastructure.github.GitHubHttp.Reply;

/**
 * Los tokens de instalación, en memoria. Cada uno se pide para un solo repositorio y un solo permiso (criterio 27), y
 * se usa hasta 60 s antes de vencer (criterio 28). La clave lleva las tres cosas: uno de lectura nunca se entrega para
 * escribir, ni el de un repositorio para otro.
 *
 * <p>Con hilos: el primero que necesita un token lo pide y los demás esperan ese mismo pedido, sin frenar a los que
 * usan otro repositorio. Un pedido que falla les falla a los que lo esperaban y no queda guardado.
 */
final class InstallationTokens {

	static final Duration SAFETY_MARGIN = Duration.ofSeconds(60);

	/** El permiso mínimo de cada operación. */
	enum Access {
		READ("contents", "read"),
		WRITE("contents", "write"),
		/** Crear un repositorio: es de la cuenta, no hay todavía un repositorio que nombrar. */
		CREATE("administration", "write");

		private final Map<String, String> permissions;

		Access(String permission, String level) {
			this.permissions = Map.of(permission, level);
		}
	}

	/** @param repository vacío solo con {@link Access#CREATE} */
	private record Key(long installationId, String repository, Access access) {
	}

	private record Issued(GitToken token, Instant expiresAt) {

		private boolean isUsableAt(Instant now) {
			// El margen se le suma a la hora y no se le resta al vencimiento, que lo pone GitHub y puede ser el mínimo de Instant.
			return now.plus(SAFETY_MARGIN).isBefore(expiresAt);
		}
	}

	private final Map<Key, CompletableFuture<Issued>> tokens = new ConcurrentHashMap<>();
	private final GitHubHttp http;
	private final GitHubApp app;
	private final Clock clock;

	InstallationTokens(GitHubHttp http, GitHubApp app, Clock clock) {
		this.http = http;
		this.app = app;
		this.clock = clock;
	}

	GitToken toRead(GitRepository repository) {
		return get(new Key(repository.installationId(), repository.name(), Access.READ));
	}

	GitToken toWrite(GitRepository repository) {
		return get(new Key(repository.installationId(), repository.name(), Access.WRITE));
	}

	GitToken toCreateRepositories(long installationId) {
		return get(new Key(installationId, "", Access.CREATE));
	}

	/** Saca un token que GitHub dejó de aceptar: el próximo pedido usa otro. */
	void forget(GitToken rejected) {
		tokens.values().removeIf(issued -> isDone(issued) && issued.join().token() == rejected);
	}

	private GitToken get(Key key) {
		Instant now = clock.instant();
		CompletableFuture<Issued> mine = new CompletableFuture<>();
		CompletableFuture<Issued> current = tokens.compute(key,
				(same, known) -> known == null || isUnusable(known, now) ? mine : known);
		if (current != mine) {
			return await(current);
		}
		try {
			// Lo vencido de otros repositorios se va acá: la memoria no crece con cada intento que se abre. Adentro del
			// try: si algo falla, el pedido anotado no queda sin nadie que lo complete.
			tokens.values().removeIf(known -> known != mine && isUnusable(known, now));
			Issued issued = request(key);
			mine.complete(issued);
			return issued.token();
		} catch (RuntimeException | Error e) {
			tokens.remove(key, mine);
			mine.completeExceptionally(e instanceof GitHostException ? e : new GitHostException(Reason.UNAVAILABLE, null));
			throw e;
		}
	}

	private static GitToken await(CompletableFuture<Issued> requested) {
		try {
			return requested.join().token();
		} catch (CompletionException e) {
			throw (GitHostException) e.getCause();
		}
	}

	private static boolean isDone(CompletableFuture<Issued> issued) {
		return issued.isDone() && !issued.isCompletedExceptionally();
	}

	private static boolean isUnusable(CompletableFuture<Issued> issued, Instant now) {
		return issued.isDone() && (issued.isCompletedExceptionally() || !issued.join().isUsableAt(now));
	}

	private Issued request(Key key) {
		Map<String, Object> body = key.access() == Access.CREATE
				? Map.of("permissions", key.access().permissions)
				: Map.of("permissions", key.access().permissions, "repositories", List.of(key.repository()));
		Reply reply = http.api("pedir un token", "POST", "/app/installations/" + key.installationId() + "/access_tokens",
				app.jwt(clock.instant()), body);
		if (reply.status() == 422 && key.access() != Access.CREATE) {
			// La instalación no ve ese repositorio. GitHub contesta lo mismo si a la App le falta el permiso.
			throw new GitHostException(Reason.NOT_FOUND, reply.status());
		}
		if (reply.status() != 201) {
			// También un 404: la instalación no está, que no es lo mismo que un repositorio que no está.
			throw GitHubHttp.unavailable("pedir un token", "no lo dio", reply.status());
		}
		return reply.read(json -> new Issued(GitToken.of(GitHubHttp.text(json, "token")),
				Instant.parse(GitHubHttp.text(json, "expires_at"))));
	}
}
