package com.aulaquest.platform.infrastructure.security;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalLong;
import java.util.function.LongSupplier;

/**
 * Un balde de fichas por clave, en memoria (la aplicación corre en una sola instancia): entran
 * {@code requests} de golpe y se reponen a razón de {@code requests} por {@code window}.
 *
 * <p>Guarda como mucho {@code maxKeys} claves. Al pasarse olvida la que hace más que no se usa, que
 * vuelve a empezar con el balde lleno: llenar la tabla nunca deja afuera a nadie.
 */
class RateLimiter {

	private final int requests;
	private final double refillPerNano;
	private final LongSupplier nanoTime;
	private final Map<String, Bucket> buckets;

	RateLimiter(int requests, Duration window, int maxKeys, LongSupplier nanoTime) {
		if (requests < 1 || maxKeys < 1 || !window.isPositive()) {
			throw new IllegalArgumentException("El tope de pedidos, la ventana y la cantidad de claves son positivos.");
		}
		this.requests = requests;
		this.refillPerNano = (double) requests / window.toNanos();
		this.nanoTime = nanoTime;
		this.buckets = new LinkedHashMap<>(16, 0.75f, true) {
			@Override
			protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
				return size() > maxKeys;
			}
		};
	}

	/** @return vacío si el pedido pasa; si no, los segundos que faltan para la próxima ficha */
	synchronized OptionalLong acquire(String key) {
		long now = nanoTime.getAsLong();
		Bucket bucket = buckets.computeIfAbsent(key, unused -> new Bucket(requests, now));
		bucket.tokens = Math.min(requests, bucket.tokens + (now - bucket.at) * refillPerNano);
		bucket.at = now;
		if (bucket.tokens >= 1) {
			bucket.tokens--;
			return OptionalLong.empty();
		}
		return OptionalLong.of(Math.max(1, (long) Math.ceil((1 - bucket.tokens) / refillPerNano / 1e9)));
	}

	synchronized int size() {
		return buckets.size();
	}

	private static final class Bucket {

		private double tokens;
		private long at;

		Bucket(double tokens, long at) {
			this.tokens = tokens;
			this.at = at;
		}
	}
}
