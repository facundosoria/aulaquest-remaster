package com.aulaquest.economy.api;

import java.util.UUID;

import com.aulaquest.economy.api.dto.AccountResponse;
import com.aulaquest.economy.api.dto.CoinMovementResponse;
import com.aulaquest.economy.api.dto.ItemResponse;
import com.aulaquest.economy.api.dto.LifeMovementResponse;
import com.aulaquest.economy.application.EconomyAccountService;
import com.aulaquest.economy.domain.EconomyPermissions;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Las cuentas de una cohorte: la propia del alumno, y las de todos para el personal. */
@RestController
@RequestMapping("/api/v1/economy/cohorts/{cohortId}/accounts")
public class EconomyAccountController {

	private final EconomyAccountService accounts;

	public EconomyAccountController(EconomyAccountService accounts) {
		this.accounts = accounts;
	}

	@RequirePermission(EconomyPermissions.ACCOUNTS_SELF)
	@GetMapping("/me")
	public AccountResponse mine(@PathVariable UUID cohortId) {
		return AccountResponse.of(accounts.mine(CurrentUser.require(), cohortId));
	}

	@RequirePermission(EconomyPermissions.ACCOUNTS_SELF)
	@GetMapping("/me/coin-movements")
	public PageResponse<CoinMovementResponse> myCoins(@PathVariable UUID cohortId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(accounts.coinMovements(CurrentUser.require(), cohortId, null, page, size),
				CoinMovementResponse::of);
	}

	@RequirePermission(EconomyPermissions.ACCOUNTS_SELF)
	@GetMapping("/me/life-movements")
	public PageResponse<LifeMovementResponse> myLives(@PathVariable UUID cohortId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(accounts.lifeMovements(CurrentUser.require(), cohortId, null, page, size),
				LifeMovementResponse::of);
	}

	@RequirePermission(EconomyPermissions.ACCOUNTS_SELF)
	@GetMapping("/me/items")
	public PageResponse<ItemResponse> myItems(@PathVariable UUID cohortId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(accounts.items(CurrentUser.require(), cohortId, null, page, size), ItemResponse::of);
	}

	/** El permiso dice que puede ver cuentas; en qué cohorte, su papel. */
	@RequirePermission(EconomyPermissions.ACCOUNTS_READ)
	@GetMapping
	public PageResponse<AccountResponse> list(@PathVariable UUID cohortId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(accounts.list(CurrentUser.require(), cohortId, page, size), AccountResponse::of);
	}

	@RequirePermission(EconomyPermissions.ACCOUNTS_READ)
	@GetMapping("/{studentId}")
	public AccountResponse one(@PathVariable UUID cohortId, @PathVariable UUID studentId) {
		return AccountResponse.of(accounts.one(CurrentUser.require(), cohortId, studentId));
	}

	@RequirePermission(EconomyPermissions.ACCOUNTS_READ_ALL)
	@GetMapping("/{studentId}/coin-movements")
	public PageResponse<CoinMovementResponse> coins(@PathVariable UUID cohortId, @PathVariable UUID studentId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(accounts.coinMovements(CurrentUser.require(), cohortId, studentId, page, size),
				CoinMovementResponse::of);
	}

	@RequirePermission(EconomyPermissions.ACCOUNTS_READ_ALL)
	@GetMapping("/{studentId}/life-movements")
	public PageResponse<LifeMovementResponse> lives(@PathVariable UUID cohortId, @PathVariable UUID studentId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(accounts.lifeMovements(CurrentUser.require(), cohortId, studentId, page, size),
				LifeMovementResponse::of);
	}

	@RequirePermission(EconomyPermissions.ACCOUNTS_READ_ALL)
	@GetMapping("/{studentId}/items")
	public PageResponse<ItemResponse> items(@PathVariable UUID cohortId, @PathVariable UUID studentId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(accounts.items(CurrentUser.require(), cohortId, studentId, page, size), ItemResponse::of);
	}
}
