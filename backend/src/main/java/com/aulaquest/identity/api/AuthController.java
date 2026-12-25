package com.aulaquest.identity.api;

import java.time.Instant;

import com.aulaquest.identity.api.dto.ActivationRequest;
import com.aulaquest.identity.api.dto.AccountResponse;
import com.aulaquest.identity.api.dto.AdminRecoveryRequest;
import com.aulaquest.identity.api.dto.RenameRequest;
import com.aulaquest.identity.api.dto.ChallengeResponse;
import com.aulaquest.identity.api.dto.LoginRequest;
import com.aulaquest.identity.api.dto.PasswordChangeRequest;
import com.aulaquest.identity.api.dto.PasswordResetConfirmRequest;
import com.aulaquest.identity.api.dto.PasswordResetRequest;
import com.aulaquest.identity.api.dto.RefreshResponse;
import com.aulaquest.identity.api.dto.ResendCodeRequest;
import com.aulaquest.identity.api.dto.SessionResponse;
import com.aulaquest.identity.api.dto.VerifyCodeRequest;
import com.aulaquest.identity.application.AdminRecoveryService;
import com.aulaquest.identity.application.OwnNameService;
import com.aulaquest.identity.application.InvitationService;
import com.aulaquest.identity.application.IssuedSession;
import com.aulaquest.identity.application.LoginResult;
import com.aulaquest.identity.application.PasswordService;
import com.aulaquest.identity.application.SecondFactorService;
import com.aulaquest.identity.application.SessionService;
import com.aulaquest.platform.spi.security.AllowedBeforePasswordChange;
import com.aulaquest.platform.spi.security.AllowedBeforeTerms;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final SessionService sessions;
	private final SecondFactorService secondFactor;
	private final PasswordService passwords;
	private final InvitationService invitations;
	private final SessionCookies cookies;
	private final AdminRecoveryService recovery;
	private final OwnNameService names;

	public AuthController(SessionService sessions, SecondFactorService secondFactor, PasswordService passwords,
			InvitationService invitations, SessionCookies cookies, AdminRecoveryService recovery,
			OwnNameService names) {
		this.names = names;
		this.recovery = recovery;
		this.sessions = sessions;
		this.secondFactor = secondFactor;
		this.passwords = passwords;
		this.invitations = invitations;
		this.cookies = cookies;
	}

	/** 200 si ya entró; 202 si falta el código que se le mandó por correo. */
	@PublicEndpoint
	@PostMapping("/login")
	public ResponseEntity<Object> login(@Valid @RequestBody LoginRequest request) {
		return switch (sessions.login(request.organization(), request.email(), request.password())) {
			case LoginResult.SignedIn signedIn -> signedIn(signedIn.session());
			case LoginResult.CodeRequired pending ->
					ResponseEntity.accepted().body(ChallengeResponse.of(pending.challenge()));
		};
	}

	@PublicEndpoint
	@PostMapping("/2fa/verify")
	public ResponseEntity<Object> verifyCode(@Valid @RequestBody VerifyCodeRequest request) {
		return signedIn(secondFactor.verify(request.challengeId(), request.code()));
	}

	@PublicEndpoint
	@PostMapping("/2fa/resend")
	public ChallengeResponse resendCode(@Valid @RequestBody ResendCodeRequest request) {
		return ChallengeResponse.of(secondFactor.resend(request.challengeId()));
	}

	/** Responde lo mismo exista o no una cuenta con ese email. */
	@PublicEndpoint
	@PostMapping("/password/reset")
	public ResponseEntity<Void> requestPasswordReset(@Valid @RequestBody PasswordResetRequest request) {
		passwords.requestReset(request.organization(), request.email());
		return ResponseEntity.noContent().build();
	}

	@PublicEndpoint
	@PostMapping("/password/reset/confirm")
	public ResponseEntity<Void> confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request) {
		passwords.confirmReset(request.token(), request.newPassword());
		return ResponseEntity.noContent().build();
	}

	/** El enlace de una invitación: la persona elige su clave. No deja la sesión abierta. */
	@PublicEndpoint
	@PostMapping("/activation")
	public ResponseEntity<Void> activate(@Valid @RequestBody ActivationRequest request) {
		invitations.activate(request.token(), request.password(), request.termsVersion());
		return ResponseEntity.noContent().build();
	}

	/** Con el código que emite el comando del servidor: el administrador elige correo y clave nuevos. */
	@PublicEndpoint
	@PostMapping("/admin-recovery")
	public ResponseEntity<Void> recoverAdmin(@Valid @RequestBody AdminRecoveryRequest request) {
		recovery.redeem(request.token(), request.email(), request.password());
		return ResponseEntity.noContent().build();
	}

	/** Cierra todas las sesiones, también esta: por eso borra las cookies. */
	@Authenticated
	@AllowedBeforePasswordChange
	@AllowedBeforeTerms
	@PostMapping("/password/change")
	public ResponseEntity<Void> changePassword(@Valid @RequestBody PasswordChangeRequest request) {
		passwords.change(CurrentUser.require(), request.currentPassword(), request.newPassword());
		return ResponseEntity.noContent().headers(cookies.cleared()).build();
	}

	/** Público porque se llama justo cuando el token de acceso ya venció: lo que identifica es la cookie de renovación. */
	@PublicEndpoint
	@PostMapping("/refresh")
	public ResponseEntity<RefreshResponse> refresh(
			@CookieValue(name = SessionCookies.REFRESH, required = false) String refreshToken) {
		IssuedSession issued = sessions.refresh(refreshToken);
		return ResponseEntity.ok().headers(cookies.of(issued)).body(new RefreshResponse(issued.accessExpiresAt()));
	}

	/** Público por lo mismo que renovar, y porque salir sin sesión no es un error. */
	@PublicEndpoint
	@PostMapping("/logout")
	public ResponseEntity<Void> logout(
			@CookieValue(name = SessionCookies.REFRESH, required = false) String refreshToken) {
		sessions.logout(refreshToken, CurrentUser.find());
		return ResponseEntity.noContent().headers(cookies.cleared()).build();
	}

	@Authenticated
	@AllowedBeforePasswordChange
	@AllowedBeforeTerms
	@GetMapping("/me")
	public SessionResponse me(@RequestAttribute(CookieRequestAuthenticator.ACCESS_EXPIRES_AT) Instant accessExpiresAt) {
		return SessionResponse.of(sessions.current(CurrentUser.require()), accessExpiresAt);
	}

	/** Corregir el nombre propio. */
	@Authenticated
	@PatchMapping("/me")
	public AccountResponse rename(@Valid @RequestBody RenameRequest request) {
		return AccountResponse.of(names.rename(CurrentUser.require(), request.firstNames(), request.lastNames()));
	}

	private ResponseEntity<Object> signedIn(IssuedSession issued) {
		return ResponseEntity.ok().headers(cookies.of(issued))
				.body(SessionResponse.of(issued.session(), issued.accessExpiresAt()));
	}
}
