package com.aulaquest.identity.api;

import com.aulaquest.identity.api.dto.TermsAcceptanceRequest;
import com.aulaquest.identity.api.dto.TermsResponse;
import com.aulaquest.identity.application.TermsAcceptanceService;
import com.aulaquest.identity.application.TermsAcceptanceView;
import com.aulaquest.identity.application.TermsReadingService;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.AllowedBeforeTerms;
import com.aulaquest.platform.spi.security.Authenticated;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Los términos para quien los tiene que leer y aceptar. */
@RestController
@RequestMapping("/api/v1/auth/terms")
public class AuthTermsController {

	private final TermsReadingService reading;
	private final TermsAcceptanceService acceptance;

	public AuthTermsController(TermsReadingService reading, TermsAcceptanceService acceptance) {
		this.reading = reading;
		this.acceptance = acceptance;
	}

	/** Público: se lee antes de activar la cuenta. */
	@PublicEndpoint
	@GetMapping
	public TermsResponse current(@RequestParam String organization) {
		return reading.current(organization).map(TermsResponse::of).orElseGet(TermsResponse::none);
	}

	@PublicEndpoint
	@GetMapping("/{number}")
	public TermsResponse published(@RequestParam String organization, @PathVariable int number) {
		return TermsResponse.of(reading.published(organization, number));
	}

	@Authenticated
	@AllowedBeforeTerms
	@PostMapping("/acceptances")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void accept(@Valid @RequestBody TermsAcceptanceRequest request) {
		acceptance.accept(CurrentUser.require(), request.version());
	}

	/** Las propias. */
	@Authenticated
	@AllowedBeforeTerms
	@GetMapping("/acceptances")
	public PageResponse<TermsAcceptanceView> acceptances(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(reading.ownAcceptances(CurrentUser.require(), page, size), view -> view);
	}
}
