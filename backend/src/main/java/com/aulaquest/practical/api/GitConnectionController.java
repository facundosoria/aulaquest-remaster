package com.aulaquest.practical.api;

import java.net.URI;
import java.util.Locale;

import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.practical.api.dto.ConnectionLinkResponse;
import com.aulaquest.practical.api.dto.ConnectionResponse;
import com.aulaquest.practical.application.CallbackResult;
import com.aulaquest.practical.application.GitConnectionService;
import com.aulaquest.practical.domain.PracticalPermissions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** La conexión de la organización con GitHub. */
@RestController
@RequestMapping("/api/v1/practical/git")
public class GitConnectionController {

	private final GitConnectionService connections;
	/** El mismo front que usa {@code identity} en sus enlaces. */
	private final String frontUrl;

	public GitConnectionController(GitConnectionService connections,
			@Value("${aulaquest.identity.front-url}") String frontUrl) {
		this.connections = connections;
		this.frontUrl = frontUrl.endsWith("/") ? frontUrl.substring(0, frontUrl.length() - 1) : frontUrl;
	}

	@RequirePermission(PracticalPermissions.GIT_MANAGE)
	@PostMapping("/github/connection-requests")
	public ConnectionLinkResponse request() {
		return ConnectionLinkResponse.of(connections.requestConnection(CurrentUser.require()));
	}

	/**
	 * A donde vuelve GitHub. Lo autorizan el {@code state} y el {@code code}. La redirección sale de la configuración
	 * y de una lista cerrada de resultados: nada del pedido va en ella.
	 */
	@PublicEndpoint
	@GetMapping("/github/callback")
	public ResponseEntity<Void> callback(@RequestParam(name = "state", required = false) String state,
			@RequestParam(name = "installation_id", required = false) String installationId,
			@RequestParam(name = "code", required = false) String code) {
		CallbackResult result = connections.complete(state, installationId, code);
		// Sin un state válido no se sabe de qué organización es: va a la página de error.
		String page = result == CallbackResult.INVALID_STATE ? "/git-error" : "/admin/git";
		return ResponseEntity.status(HttpStatus.FOUND)
				.location(URI.create(frontUrl + page + "?result=" + result.name().toLowerCase(Locale.ROOT)))
				// La dirección del callback lleva el state y el code.
				.header("Referrer-Policy", "no-referrer")
				.build();
	}

	@RequirePermission(PracticalPermissions.GIT_MANAGE)
	@GetMapping("/connection")
	public ConnectionResponse connection() {
		return connections.connection().map(ConnectionResponse::of).orElse(ConnectionResponse.NONE);
	}

	@RequirePermission(PracticalPermissions.GIT_MANAGE)
	@DeleteMapping("/connection")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void disconnect() {
		connections.disconnect(CurrentUser.require());
	}
}
