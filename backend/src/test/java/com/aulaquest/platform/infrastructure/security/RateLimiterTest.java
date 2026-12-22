package com.aulaquest.platform.infrastructure.security;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterTest {

	private static final Duration MINUTE = Duration.ofMinutes(1);

	private final AtomicLong now = new AtomicLong();

	@Test
	void de_fabrica_son_600_por_minuto() {
		SecuritySettings.RateLimit factory = new SecuritySettings(null, null, null).rateLimit();

		assertThat(factory.requests()).isEqualTo(600);
		assertThat(factory.window()).isEqualTo(MINUTE);
		assertThat(factory.trustedProxies()).isEmpty();
	}

	@Test
	void pasado_el_tope_dice_cuanto_esperar_y_despues_deja_pasar() {
		RateLimiter limiter = new RateLimiter(2, MINUTE, 10, now::get);
		assertThat(limiter.acquire("a")).isEmpty();
		assertThat(limiter.acquire("a")).isEmpty();

		assertThat(limiter.acquire("a")).isEqualTo(OptionalLong.of(30));
		assertThat(limiter.acquire("b")).isEmpty();

		now.addAndGet(Duration.ofSeconds(30).toNanos());
		assertThat(limiter.acquire("a")).isEmpty();
		assertThat(limiter.acquire("a")).isPresent();
	}

	@Test
	void muchas_claves_no_hacen_crecer_la_memoria_ni_dejan_afuera_a_nadie() {
		RateLimiter limiter = new RateLimiter(1, MINUTE, 100, now::get);
		assertThat(limiter.acquire("insistente")).isEmpty();

		for (int i = 0; i < 10_000; i++) {
			assertThat(limiter.acquire("ip-" + i)).isEmpty();
			// Quien sigue insistiendo no se olvida por más que lleguen claves nuevas.
			assertThat(limiter.acquire("insistente")).isPresent();
		}

		assertThat(limiter.size()).isEqualTo(100);
	}

	@Test
	void con_varios_hilos_a_la_vez_no_pasa_ni_uno_de_mas() throws Exception {
		int threads = 8;
		int each = 20_000;
		int limit = threads * each / 2;
		try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
			for (int round = 0; round < 5; round++) {
				RateLimiter limiter = new RateLimiter(limit, MINUTE, 10, now::get);
				CountDownLatch start = new CountDownLatch(1);
				List<Future<Integer>> passed = new ArrayList<>();
				for (int t = 0; t < threads; t++) {
					passed.add(pool.submit(() -> {
						start.await();
						int count = 0;
						for (int i = 0; i < each; i++) {
							if (limiter.acquire("escuela").isEmpty()) {
								count++;
							}
						}
						return count;
					}));
				}
				start.countDown();

				int total = 0;
				for (Future<Integer> future : passed) {
					total += future.get();
				}
				assertThat(total).isEqualTo(limit);
			}
		}
	}
}
