package com.aulaquest.market.domain;

/**
 * Los permisos de este módulo, con nombres nuevos (el viejo mezclaba {@code offer},
 * {@code catalog-management} y {@code store} para lo mismo, {@code reg:2778-2952}). Qué rol trae cada
 * uno lo dice {@code MarketPermissionGrants}; en qué cohorte vale, el papel ({@link MarketAccess}).
 */
public final class MarketPermissions {

	/** Ver las plantillas ({@code market.template.read}). */
	public static final String TEMPLATES_READ = "market.templates.read";
	/** Ver las ofertas de una cohorte donde tiene papel, también las inactivas ({@code market.catalog-management.read}). */
	public static final String OFFERS_READ = "market.offers.read";
	/** Publicar y editar ofertas donde tiene papel de escritura ({@code market.offer.write}). */
	public static final String OFFERS_WRITE = "market.offers.write";
	/** Todo lo de las ofertas y la tienda en cualquier cohorte de la organización (el administrador). */
	public static final String OFFERS_MANAGE_ALL = "market.offers.manage-all";
	/** Ver la tienda de la cohorte que cursa ({@code market.store.read}). */
	public static final String STORE_READ = "market.store.read";
	/** Comprar en la cohorte que cursa ({@code market.order.purchase}). */
	public static final String ORDERS_PURCHASE = "market.orders.purchase";
	/** Ver las compras propias ({@code market.order.read}). */
	public static final String ORDERS_SELF = "market.orders.self";

	private MarketPermissions() {
	}
}
