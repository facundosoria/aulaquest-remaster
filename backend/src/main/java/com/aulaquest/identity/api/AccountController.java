package com.aulaquest.identity.api;

import java.net.URI;
import java.util.UUID;

import com.aulaquest.identity.api.dto.AccountResponse;
import com.aulaquest.identity.api.dto.ChangeRoleRequest;
import com.aulaquest.identity.api.dto.CreateAccountRequest;
import com.aulaquest.identity.api.dto.DeactivationRequest;
import com.aulaquest.identity.api.dto.InviteAccountRequest;
import com.aulaquest.identity.application.AccountRoleService;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.application.AccountStatusService;
import com.aulaquest.identity.application.AccountView;
import com.aulaquest.identity.application.InvitationService;
import com.aulaquest.identity.domain.IdentityPermissions;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Las cuentas de la organización de quien pregunta. */
@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

	private final AccountService accounts;
	private final InvitationService invitations;

	private final AccountStatusService statuses;
	private final AccountRoleService roles;

	public AccountController(AccountService accounts, InvitationService invitations, AccountStatusService statuses,
			AccountRoleService roles) {
		this.roles = roles;
		this.accounts = accounts;
		this.invitations = invitations;
		this.statuses = statuses;
	}

	@RequirePermission(IdentityPermissions.ACCOUNTS_INVITE)
	@PutMapping("/{id}/role")
	public AccountResponse changeRole(@PathVariable UUID id, @Valid @RequestBody ChangeRoleRequest request) {
		return AccountResponse.of(roles.change(CurrentUser.require(), id, request.role()));
	}

	/** Corta el acceso en el acto: cierra sus sesiones. */
	@RequirePermission(IdentityPermissions.ACCOUNTS_INVITE)
	@PostMapping("/{id}/suspension")
	public ResponseEntity<Void> suspend(@PathVariable UUID id) {
		statuses.suspend(CurrentUser.require(), id);
		return ResponseEntity.noContent().build();
	}

	/** Reactiva una suspendida. Las sesiones de antes no vuelven. */
	@RequirePermission(IdentityPermissions.ACCOUNTS_INVITE)
	@DeleteMapping("/{id}/suspension")
	public ResponseEntity<Void> reactivate(@PathVariable UUID id) {
		statuses.reactivate(CurrentUser.require(), id);
		return ResponseEntity.noContent().build();
	}

	/** La baja no se deshace: pide de nuevo la clave de quien la hace y el correo de la cuenta. */
	@RequirePermission(IdentityPermissions.ACCOUNTS_INVITE)
	@PostMapping("/{id}/deactivation")
	public ResponseEntity<Void> deactivate(@PathVariable UUID id, @Valid @RequestBody DeactivationRequest request) {
		statuses.deactivate(CurrentUser.require(), id, request.currentPassword(), request.email(), request.challengeId(),
				request.code());
		return ResponseEntity.noContent().build();
	}

	@RequirePermission(IdentityPermissions.ACCOUNTS_READ)
	@GetMapping
	public PageResponse<AccountResponse> list(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(accounts.list(page, size), AccountResponse::of);
	}

	@RequirePermission(IdentityPermissions.ACCOUNTS_READ)
	@GetMapping("/{id}")
	public AccountResponse get(@PathVariable UUID id) {
		return AccountResponse.of(accounts.get(id));
	}

	@RequirePermission(IdentityPermissions.ACCOUNTS_INVITE)
	@PostMapping("/invitations")
	public ResponseEntity<AccountResponse> invite(@Valid @RequestBody InviteAccountRequest request) {
		AccountView invited = invitations.invite(CurrentUser.require(), request.email(), request.firstNames(),
				request.lastNames(), request.role());
		return ResponseEntity.created(URI.create("/api/v1/accounts/" + invited.id())).body(AccountResponse.of(invited));
	}

	/** Reenvía la invitación de una cuenta pendiente: el enlace anterior deja de servir. */
	@RequirePermission(IdentityPermissions.ACCOUNTS_INVITE)
	@PostMapping("/{id}/invitation")
	public ResponseEntity<Void> resendInvitation(@PathVariable UUID id) {
		invitations.resend(CurrentUser.require(), id);
		return ResponseEntity.noContent().build();
	}

	/** Anula la invitación: la cuenta pendiente queda desactivada. */
	@RequirePermission(IdentityPermissions.ACCOUNTS_INVITE)
	@DeleteMapping("/{id}/invitation")
	public ResponseEntity<Void> cancelInvitation(@PathVariable UUID id) {
		invitations.cancel(CurrentUser.require(), id);
		return ResponseEntity.noContent().build();
	}

	@RequirePermission(IdentityPermissions.ACCOUNTS_CREATE)
	@PostMapping
	public ResponseEntity<AccountResponse> create(@Valid @RequestBody CreateAccountRequest request) {
		AccountView created = accounts.createAdministrator(request.email(), request.firstNames(),
				request.lastNames(), request.password());
		return ResponseEntity.created(URI.create("/api/v1/accounts/" + created.id())).body(AccountResponse.of(created));
	}
}
