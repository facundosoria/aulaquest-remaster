package com.aulaquest.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.ai.application.SettingsInput;
import com.aulaquest.ai.application.SettingsService;
import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.port.AiInstallation;
import com.aulaquest.ai.domain.port.ModelProvider;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Criterios 11 y 22: ver y cambiar los ajustes, quién puede y qué valores entran. */
@IntegrationTest
class AjustesIaIT {

	private static final String URL = "/api/v1/ai/settings";
	private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() { };

	private final TestOrganizations organizations;
	private final SettingsService service;
	private final AiInstallation installation;
	private final ModelProvider provider;
	private final OrgSettings settings;
	private final PlatformTransactionManager transactions;
	private final JdbcTemplate jdbc;

	@Autowired
	AjustesIaIT(TestOrganizations organizations, SettingsService service, AiInstallation installation,
			ModelProvider provider, OrgSettings settings, PlatformTransactionManager transactions, JdbcTemplate jdbc) {
		this.organizations = organizations;
		this.service = service;
		this.installation = installation;
		this.provider = provider;
		this.settings = settings;
		this.transactions = transactions;
		this.jdbc = jdbc;
	}

	@Test
	void sin_cambiar_nada_esta_apagada_con_los_valores_de_fabrica_y_sin_secretos() {
		TestOrganization school = organizations.create();

		Map<String, Object> body = school.as(Role.ADMIN).get().uri(URL).exchange().expectStatus().isOk()
				.expectHeader().contentType(MediaType.APPLICATION_JSON)
				.expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
				.expectBody(MAP).returnResult().getResponseBody();

		assertThat(body).containsOnlyKeys("enabled", "tutorEnabled", "limits", "provider", "model", "ceilings")
				.containsEntry("enabled", false).containsEntry("tutorEnabled", false)
				.containsEntry("provider", "scripted").containsEntry("model", null);
		assertThat(body.get("limits").toString()).isEqualTo("{orgDailyCalls=2000, orgDailyTokens=2000000, "
				+ "orgDailyCostUsd=5, userDailyCalls=60, userDailyTokens=50000, tutorMessagesPerChallenge=15}");
		assertThat(body.get("ceilings").toString()).isEqualTo("{orgDailyCalls=20000, orgDailyTokens=20000000, "
				+ "orgDailyCostUsd=50, userDailyCalls=200, userDailyTokens=600000, tutorMessagesPerChallenge=100}");
	}

	@Test
	void solo_el_administrador_y_cada_organizacion_ve_los_suyos() {
		TestOrganization school = organizations.create();
		for (Role role : new Role[] {Role.GESTOR, Role.PROFESSOR, Role.STUDENT}) {
			school.as(role).get().uri(URL).exchange().expectStatus().isForbidden();
			put(school.as(role), body(limits())).expectStatus().isForbidden();
		}

		put(school.as(Role.ADMIN), body(limits())).expectStatus().isOk();

		Map<String, Object> own = get(school.as(Role.ADMIN));
		assertThat(own).containsEntry("enabled", true);
		assertThat(own.get("limits").toString()).contains("orgDailyCalls=10,", "orgDailyCostUsd=1.25");
		assertThat(get(organizations.create().as(Role.ADMIN))).containsEntry("enabled", false);
		assertThat(jdbc.queryForObject("SELECT updated_by FROM ai_org_settings WHERE organization_id = ?",
				UUID.class, school.id())).isEqualTo(school.user(Role.ADMIN).id());
	}

	/** Criterio 11. */
	@Test
	void los_topes_van_de_cero_a_los_techos() {
		TestOrganization school = organizations.create();
		RestTestClient admin = school.as(Role.ADMIN);
		Map<String, Object> ceilings = Map.of("orgDailyCalls", 20_000, "orgDailyTokens", 20_000_000,
				"orgDailyCostUsd", 50, "userDailyCalls", 200, "userDailyTokens", 600_000,
				"tutorMessagesPerChallenge", 100);

		put(admin, body(new LinkedHashMap<>(ceilings))).expectStatus().isOk();
		Map<String, Object> zeros = new LinkedHashMap<>();
		ceilings.keySet().forEach(name -> zeros.put(name, 0));
		put(admin, body(zeros)).expectStatus().isOk();

		for (String name : ceilings.keySet()) {
			int ceiling = ((Number) ceilings.get(name)).intValue();
			for (Object wrong : new Object[] {ceiling + 1, -1, null}) {
				Map<String, Object> limits = new LinkedHashMap<>(ceilings);
				limits.put(name, wrong);
				rejected(admin, body(limits), "limits." + name);
			}
		}
		Map<String, Object> thirds = new LinkedHashMap<>(ceilings);
		thirds.put("orgDailyCostUsd", new BigDecimal("1.001"));
		rejected(admin, body(thirds), "limits.orgDailyCostUsd");
		Map<String, Object> decimal = new LinkedHashMap<>(ceilings);
		decimal.put("orgDailyCalls", 1.5);
		put(admin, body(decimal)).expectStatus().isBadRequest();
		Map<String, Object> missing = body(ceilings);
		missing.remove("enabled");
		rejected(admin, missing, "enabled");
		put(admin, Map.of("enabled", true, "tutorEnabled", true)).expectStatus().isBadRequest();
		// Nada de lo rechazado cambió lo guardado.
		assertThat(get(admin).get("limits").toString()).contains("orgDailyCalls=0,");
	}

	/**
	 * Quien manda lo mismo que hay guardado (con el reloj quieto, hasta el autor y la hora) igual espera al otro,
	 * relee y escribe: queda lo último que se pidió.
	 */
	@Test
	void dos_cambios_a_la_vez_se_ordenan_por_la_fila() throws Exception {
		UUID organization = UUID.randomUUID();
		AiOrgSettings.Limits read = AiOrgSettings.FACTORY;
		SettingsInput same = input(read);
		SettingsService frozen = new SettingsService(settings, installation, provider, transactions,
				new Puerta.Reloj("2026-12-22T10:00:00Z"));
		UUID admin = UUID.randomUUID();
		TenantScope.call(organization, () -> frozen.update(admin, same));
		TransactionTemplate transaction = new TransactionTemplate(transactions);

		try (ExecutorService second = Executors.newSingleThreadExecutor()) {
			Future<?> waiting = TenantScope.call(organization, () -> transaction.execute(status -> {
				AiOrgSettings row = settings.findForUpdateBy().orElseThrow();
				row.change(false, false, new AiOrgSettings.Limits(1, 1, BigDecimal.ONE, 1, 1, 1), UUID.randomUUID(),
						Instant.now());
				settings.saveAndFlush(row);
				Future<?> other = second.submit(
						() -> TenantScope.call(organization, () -> frozen.update(admin, same)));
				waitUntilBlocked(other);
				return other;
			}));
			waiting.get(10, TimeUnit.SECONDS);
		}

		assertThat(TenantScope.call(organization, frozen::get).limits().orgDailyCalls()).isEqualTo(2_000);
	}

	private void waitUntilBlocked(Future<?> other) {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (!other.isDone() && jdbc.queryForObject("SELECT COUNT(*) FROM (SELECT pg_stat_clear_snapshot()) c,"
				+ " pg_stat_activity WHERE datname = current_database() AND wait_event_type = 'Lock'"
				+ " AND query ILIKE '%ai_org_settings%'", Integer.class) == 0) {
			assertThat(Instant.now()).as("el segundo tiene que quedar esperando la fila").isBefore(deadline);
			Thread.onSpinWait();
		}
	}

	private static SettingsInput input(AiOrgSettings.Limits limits) {
		return new SettingsInput(true, true, limits.orgDailyCalls(), limits.orgDailyTokens(), limits.orgDailyCostUsd(),
				limits.userDailyCalls(), limits.userDailyTokens(), limits.tutorMessagesPerChallenge());
	}

	private static Map<String, Object> limits() {
		return new LinkedHashMap<>(Map.of("orgDailyCalls", 10, "orgDailyTokens", 1_000, "orgDailyCostUsd",
				new BigDecimal("1.25"), "userDailyCalls", 3, "userDailyTokens", 500, "tutorMessagesPerChallenge", 2));
	}

	private static Map<String, Object> body(Map<String, Object> limits) {
		return new LinkedHashMap<>(Map.of("enabled", true, "tutorEnabled", true, "limits", limits));
	}

	private static RestTestClient.ResponseSpec put(RestTestClient client, Map<String, Object> body) {
		return client.put().uri(URL).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
	}

	private static Map<String, Object> get(RestTestClient client) {
		return client.get().uri(URL).exchange().expectStatus().isOk().expectBody(MAP).returnResult().getResponseBody();
	}

	private static void rejected(RestTestClient client, Map<String, Object> body, String field) {
		Map<String, Object> problem = put(client, body).expectStatus().isBadRequest().expectBody(MAP).returnResult()
				.getResponseBody();
		assertThat(problem.get("errors").toString()).contains(field + "=");
	}
}
