package com.aulaquest.market.api;

import java.util.UUID;

import com.aulaquest.market.api.dto.OrderRequest;
import com.aulaquest.market.api.dto.OrderResponse;
import com.aulaquest.market.api.dto.StoreOfferResponse;
import com.aulaquest.market.application.PurchaseResult;
import com.aulaquest.market.application.PurchaseService;
import com.aulaquest.market.application.StoreService;
import com.aulaquest.market.domain.MarketPermissions;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * La tienda del alumno y sus compras. Comprar responde 201 con la compra confirmada, o 200 si es un pedido
 * repetido con la misma clave.
 */
@RestController
@RequestMapping("/api/v1/market")
public class StoreController {

	private final StoreService store;
	private final PurchaseService purchases;

	public StoreController(StoreService store, PurchaseService purchases) {
		this.store = store;
		this.purchases = purchases;
	}

	@RequirePermission(MarketPermissions.STORE_READ)
	@GetMapping("/cohorts/{cohortId}/store")
	public PageResponse<StoreOfferResponse> store(@PathVariable UUID cohortId, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(store.store(CurrentUser.require(), cohortId, page, size), StoreOfferResponse::of);
	}

	@RequirePermission(MarketPermissions.STORE_READ)
	@GetMapping("/cohorts/{cohortId}/store/{offerId}")
	public StoreOfferResponse storeOffer(@PathVariable UUID cohortId, @PathVariable UUID offerId) {
		return StoreOfferResponse.of(store.storeOffer(CurrentUser.require(), cohortId, offerId));
	}

	@RequirePermission(MarketPermissions.ORDERS_PURCHASE)
	@PostMapping("/cohorts/{cohortId}/orders")
	public ResponseEntity<OrderResponse> purchase(@PathVariable UUID cohortId, @RequestBody OrderRequest request) {
		PurchaseResult result = purchases.purchase(CurrentUser.require(), cohortId, request.offerId(),
				request.idempotencyKey());
		return ResponseEntity.status(result.repeated() ? HttpStatus.OK : HttpStatus.CREATED)
				.body(OrderResponse.of(result.order()));
	}

	@RequirePermission(MarketPermissions.ORDERS_SELF)
	@GetMapping("/orders/me")
	public PageResponse<OrderResponse> myOrders(@RequestParam(required = false) UUID cohortId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return PageResponse.of(store.myOrders(CurrentUser.require(), cohortId, page, size), OrderResponse::of);
	}

	@RequirePermission(MarketPermissions.ORDERS_SELF)
	@GetMapping("/orders/me/{orderId}")
	public OrderResponse myOrder(@PathVariable UUID orderId) {
		return OrderResponse.of(store.myOrder(CurrentUser.require(), orderId));
	}
}
