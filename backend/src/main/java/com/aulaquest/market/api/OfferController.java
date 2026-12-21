package com.aulaquest.market.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.market.api.dto.OfferCreateRequest;
import com.aulaquest.market.api.dto.OfferResponse;
import com.aulaquest.market.api.dto.OfferUpdateRequest;
import com.aulaquest.market.api.dto.TemplateResponse;
import com.aulaquest.market.application.OfferService;
import com.aulaquest.market.domain.MarketPermissions;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Las plantillas y las ofertas de la tienda de una cohorte, para quien la maneja. */
@RestController
@RequestMapping("/api/v1/market")
public class OfferController {

	private final OfferService offers;

	public OfferController(OfferService offers) {
		this.offers = offers;
	}

	@RequirePermission(MarketPermissions.TEMPLATES_READ)
	@GetMapping("/templates")
	public List<TemplateResponse> templates() {
		return offers.templates(CurrentUser.require()).stream().map(TemplateResponse::of).toList();
	}

	@RequirePermission(MarketPermissions.OFFERS_READ)
	@GetMapping("/cohorts/{cohortId}/offers")
	public PageResponse<OfferResponse> list(@PathVariable UUID cohortId, @RequestParam(required = false) Boolean active,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(offers.list(CurrentUser.require(), cohortId, active, page, size), OfferResponse::of);
	}

	@RequirePermission(MarketPermissions.OFFERS_READ)
	@GetMapping("/cohorts/{cohortId}/offers/{offerId}")
	public OfferResponse get(@PathVariable UUID cohortId, @PathVariable UUID offerId) {
		return OfferResponse.of(offers.get(CurrentUser.require(), cohortId, offerId));
	}

	@RequirePermission(MarketPermissions.OFFERS_WRITE)
	@PostMapping("/cohorts/{cohortId}/offers")
	@ResponseStatus(HttpStatus.CREATED)
	public OfferResponse create(@PathVariable UUID cohortId, @RequestBody OfferCreateRequest request) {
		return OfferResponse.of(offers.create(CurrentUser.require(), cohortId, request.input()));
	}

	@RequirePermission(MarketPermissions.OFFERS_WRITE)
	@PatchMapping("/cohorts/{cohortId}/offers/{offerId}")
	public OfferResponse update(@PathVariable UUID cohortId, @PathVariable UUID offerId,
			@RequestBody OfferUpdateRequest request) {
		return OfferResponse.of(offers.update(CurrentUser.require(), cohortId, offerId, request.input()));
	}
}
