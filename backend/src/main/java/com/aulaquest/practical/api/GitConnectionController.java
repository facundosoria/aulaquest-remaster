package com.aulaquest.practical.api;

import java.net.URI;
import java.time.Duration;
import java.util.Locale;

import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import com.aulaquest.platform.spi.security.RequirePermission;
import com.aulaquest.practical.api.dto.ConnectionLinkResponse;
import com.aulaquest.practical.api.dto.ConnectionResponse;
import com.aulaquest.practical.application.CallbackResult;
import com.aulaquest.practical.application.ConnectionLink;
import com.aulaquest.practical.application.GitConnectionService;
import com.aulaquest.practical.application.GitConnectionService.Completion;
import com.aulaquest.practical.domain.PracticalPermissions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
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

	private static final String FLOW_COOKIE = "aq_git_flow";
	private static final String CALLBACK_PATH = "/api/v1/practical/git/github/callback";

	private final GitConnectionService connections;
	/** El mismo front que usa {@code identity} en sus enlaces. */
	private final String frontUrl;
	/** La cookie del flujo es {@code Secure} cuando lo es la de sesión. */
	private final boolean secureCookies;

	public GitConnectionController(GitConnectionService connections,
			@Value("${aulaquest.identity.front-url}") String frontUrl,
			@Value("${aulaquest.identity.cookies.secure:true}") boolean secureCookies) {
		this.secureCookies = secureCookies;
		this.connections = connections;
		this.frontUrl = frontUrl.endsWith("/") ? frontUrl.substring(0, frontUrl.length() - 1) : frontUrl;
	}

	@RequirePermission(PracticalPermissions.GIT_MANAGE)
	@PostMapping("/github/connection-requests")
	public ResponseEntity<ConnectionLinkResponse> request() {
		ConnectionLink link = connections.requestConnection(CurrentUser.require());
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, flowCookie(link.browserToken(), link.validFor()))
				.body(ConnectionLinkResponse.of(link));
	}

	/**
	 * A donde vuelve GitHub. Lo autorizan el {@code state}, el {@code code} y la cookie de quien pidió el enlace. La
	 * cookie se borra solo cuando este pedido gastó el flujo: uno ajeno no le borra la suya al legítimo. La redirección sale de la configuración
	 * y de una lista cerrada de resultados: nada del pedido va en ella.
	 */
	@PublicEndpoint
	@GetMapping("/github/callback")
	public ResponseEntity<Void> callback(@RequestParam(name = "state", required = false) String state,
			@RequestParam(name = "installation_id", required = false) String installationId,
			@RequestParam(name = "code", required = false) String code,
			@CookieValue(name = FLOW_COOKIE, required = false) String browser) {
		Completion completion = connections.complete(state, browser, installationId, code);
		CallbackResult result = completion.result();
		// Sin un state válido no se sabe de qué organización es: va a la página de error.
		String page = result == CallbackResult.INVALID_STATE ? "/git-error" : "/admin/git";
		ResponseEntity.BodyBuilder response = ResponseEntity.status(HttpStatus.FOUND);
		if (completion.stateSpent()) {
			response.header(HttpHeaders.SET_COOKIE, flowCookie("", Duration.ZERO));
		}
		return response.location(URI.create(frontUrl + page + "?result=" + result.name().toLowerCase(Locale.ROOT)))
				// La dirección del callback lleva el state y el code.
				.header("Referrer-Policy", "no-referrer")
				.build();
	}

	/** {@code Lax}: la tiene que mandar el navegador al volver de github.com. */
	private String flowCookie(String value, Duration maxAge) {
		return ResponseCookie.from(FLOW_COOKIE, value).httpOnly(true).secure(secureCookies).sameSite("Lax")
				.path(CALLBACK_PATH).maxAge(maxAge).build().toString();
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
