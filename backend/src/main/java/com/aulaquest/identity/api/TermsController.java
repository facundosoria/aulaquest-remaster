package com.aulaquest.identity.api;

import java.util.UUID;

import com.aulaquest.identity.api.dto.TermsDraftRequest;
import com.aulaquest.identity.api.dto.TermsPublishRequest;
import com.aulaquest.identity.application.TermsDraftView;
import com.aulaquest.identity.application.TermsPublishingService;
import com.aulaquest.identity.application.TermsReadingService;
import com.aulaquest.identity.application.TermsVersionSummary;
import com.aulaquest.identity.application.TermsVersionView;
import com.aulaquest.identity.domain.IdentityPermissions;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * El texto legal de la organización, para su administrador. El permiso es el de crear cuentas, que hoy tiene solo él
 * ({@code PLAN.md} §11 n.º 779).
 */
@RestController
@RequestMapping("/api/v1/terms")
public class TermsController {

	private final TermsPublishingService terms;
	private final TermsReadingService reading;

	public TermsController(TermsPublishingService terms, TermsReadingService reading) {
		this.terms = terms;
		this.reading = reading;
	}

	/** Las publicadas, la más nueva primero, con cuántas cuentas aceptaron cada una. */
	@RequirePermission(IdentityPermissions.ACCOUNTS_CREATE)
	@GetMapping("/versions")
	public PageResponse<TermsVersionSummary> versions(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(reading.versions(page, size), version -> version);
	}

	@RequirePermission(IdentityPermissions.ACCOUNTS_CREATE)
	@GetMapping("/draft")
	public TermsDraftView draft() {
		return terms.draft();
	}

	@RequirePermission(IdentityPermissions.ACCOUNTS_CREATE)
	@PutMapping("/draft")
	public TermsDraftView save(@RequestBody TermsDraftRequest request) {
		return terms.save(CurrentUser.require(), request.id(), request.revision(), request.content(),
				request.summary());
	}

	@RequirePermission(IdentityPermissions.ACCOUNTS_CREATE)
	@DeleteMapping("/draft")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void discard(@RequestParam UUID id, @RequestParam int revision) {
		terms.discard(CurrentUser.require(), id, revision);
	}

	@RequirePermission(IdentityPermissions.ACCOUNTS_CREATE)
	@PostMapping("/versions")
	@ResponseStatus(HttpStatus.CREATED)
	public TermsVersionView publish(@Valid @RequestBody TermsPublishRequest request) {
		return terms.publish(CurrentUser.require(), request.draftId(), request.draftRevision(), request.graceDays(),
				request.accept());
	}
}
