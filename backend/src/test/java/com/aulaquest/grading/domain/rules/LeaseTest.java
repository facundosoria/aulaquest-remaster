package com.aulaquest.grading.domain.rules;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class LeaseTest {

	private static final Instant AHORA = Instant.parse("2026-12-21T12:00:00Z");

	@Test
	void el_lease_son_32_bytes_al_azar_en_base64url_y_se_guarda_su_sha256() {
		Lease lease = Lease.issue(AHORA, 120);

		assertThat(lease.token()).hasSize(43).matches("[A-Za-z0-9_-]{43}");
		assertThat(lease.hash()).hasSize(64).isEqualTo(Lease.hashOf(lease.token())).isNotEqualTo(lease.token());
		assertThat(Lease.hashOfPresented(lease.token())).contains(lease.hash());
	}

	@Test
	void vence_a_los_segundos_del_trabajo_mas_150() {
		assertThat(Lease.issue(AHORA, 120).expiresAt()).isEqualTo(AHORA.plusSeconds(270));
		assertThat(Lease.expiry(AHORA, 60)).isEqualTo(AHORA.plusSeconds(210));
	}

	@Test
	void dos_leases_no_se_repiten() {
		Set<String> vistos = new HashSet<>();
		for (int i = 0; i < 1_000; i++) {
			assertThat(vistos.add(Lease.issue(AHORA, 60).token())).isTrue();
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "corto", "44", "+", "=", " ", "ñ", ".", "/"})
	void lo_que_no_tiene_forma_de_lease_no_llega_a_la_base(String caso) {
		String presentado = switch (caso) {
			case "", "corto" -> caso;
			case "44" -> "a".repeat(44);
			default -> "a".repeat(42) + caso;
		};
		assertThat(Lease.hashOfPresented(presentado)).isEmpty();
		assertThat(Lease.hashOfPresented(null)).isEmpty();
		assertThat(Lease.hashOfPresented("a".repeat(43))).isPresent();
	}

	@Test
	void la_comparacion_de_hashes_es_exacta() {
		Lease lease = Lease.issue(AHORA, 60);
		Lease otro = Lease.issue(AHORA, 60);

		assertThat(Lease.sameHash(lease.hash(), lease.hash())).isTrue();
		assertThat(Lease.sameHash(lease.hash(), otro.hash())).isFalse();
		assertThat(Lease.sameHash(lease.hash(), null)).isFalse();
		assertThat(Lease.sameHash(null, lease.hash())).isFalse();
	}
}
