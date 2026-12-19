package com.aulaquest.economy.api;

import java.util.List;
import java.util.UUID;

import com.aulaquest.economy.api.dto.CoinGrantRequest;
import com.aulaquest.economy.api.dto.CoinGrantResponse;
import com.aulaquest.economy.api.dto.CoinMovementResponse;
import com.aulaquest.economy.api.dto.ConceptResponse;
import com.aulaquest.economy.api.dto.VoidRequest;
import com.aulaquest.economy.application.GrantResult;
import com.aulaquest.economy.application.GrantService;
import com.aulaquest.economy.application.VoidResult;
import com.aulaquest.economy.domain.EconomyPermissions;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** El ajuste manual de monedas: dar, quitar y anular. 201 si se hizo ahora; 200 si es un pedido repetido. */
@RestController
@RequestMapping("/api/v1/economy/cohorts/{cohortId}/coin-grants")
public class GrantController {

	private final GrantService grants;

	public GrantController(GrantService grants) {
		this.grants = grants;
	}

	@RequirePermission(EconomyPermissions.GRANTS_WRITE)
	@GetMapping("/concepts")
	public List<ConceptResponse> concepts(@PathVariable UUID cohortId) {
		return grants.concepts(CurrentUser.require(), cohortId).stream().map(ConceptResponse::of).toList();
	}

	@RequirePermission(EconomyPermissions.GRANTS_WRITE)
	@PostMapping
	public ResponseEntity<CoinGrantResponse> grant(@PathVariable UUID cohortId, @RequestBody CoinGrantRequest request) {
		GrantResult result = grants.grant(CurrentUser.require(), cohortId, request.input());
		return ResponseEntity.status(result.repeated() ? HttpStatus.OK : HttpStatus.CREATED)
				.body(CoinGrantResponse.of(result));
	}

	@RequirePermission(EconomyPermissions.GRANTS_WRITE)
	@PostMapping("/entries/{entryId}/void")
	public ResponseEntity<CoinMovementResponse> voidEntry(@PathVariable UUID cohortId, @PathVariable UUID entryId,
			@RequestBody VoidRequest request) {
		VoidResult result = grants.voidEntry(CurrentUser.require(), cohortId, entryId, request.voidId(), request.reason());
		return ResponseEntity.status(result.repeated() ? HttpStatus.OK : HttpStatus.CREATED)
				.body(CoinMovementResponse.of(result.movement()));
	}
}
