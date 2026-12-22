package com.aulaquest.ai;

import static com.aulaquest.ai.Puerta.pedir;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.ai.application.Gateway;
import com.aulaquest.ai.domain.AiOrgSettings;
import com.aulaquest.ai.domain.port.ModelAnswer;
import com.aulaquest.ai.domain.port.OrgSettings;
import com.aulaquest.ai.domain.port.QuotaCounters;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.ai.domain.rules.FailureKind;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.ScriptedModelProvider;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;

/** Criterio 23: el consumo por día y función, sin textos ni personas, y solo el de la propia organización. */
@IntegrationTest
class ConsumoIT {

	private static final ParameterizedTypeReference<List<Map<String, Object>>> DAYS =
			new ParameterizedTypeReference<>() { };

	private final TestOrganizations organizations;
	private final Puerta puerta;

	@Autowired
	ConsumoIT(TestOrganizations organizations, OrgSettings settings, QuotaCounters counters, UsageRecords usage,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.puerta = new Puerta(settings, counters, usage, transactions);
	}

	@Test
	void suma_por_dia_y_funcion_con_sus_fallas_y_su_costo() {
		TestOrganization school = organizations.create();
		puerta.ajustes(school.id(), true, true, AiOrgSettings.FACTORY);
		ScriptedModelProvider provider = new ScriptedModelProvider();
		Puerta.Reloj clock = new Puerta.Reloj("2026-03-10T23:59:00Z");
		// Un dólar por 1.000 tokens: el costo es la suma de los tokens corrida tres lugares.
		Gateway gateway = puerta.con(provider, clock, Puerta.Instalacion.dePrueba().conTarifa("1"));
		provider.answer(new ModelAnswer("Una pista.", 40, 20));
		provider.fail(FailureKind.HTTP_4XX);
		provider.answer(new ModelAnswer("Otra pista.", 30, 10));
		pedir(gateway, school.id(), UUID.randomUUID());
		assertThatThrownBy(() -> pedir(gateway, school.id(), UUID.randomUUID())).isInstanceOf(ProblemException.class);
		clock.advance(java.time.Duration.ofMinutes(2));
		pedir(gateway, school.id(), UUID.randomUUID());

		List<Map<String, Object>> days = usage(school.as(Role.ADMIN), "2026-03-10", "2026-03-11")
				.expectStatus().isOk().expectBody(DAYS).returnResult().getResponseBody();

		assertThat(days).extracting(Map::toString).containsExactly(
				"{day=2026-03-10, function=TUTOR, calls=2, failures=1, inputTokens=40, outputTokens=20, costUsd=0.06}",
				"{day=2026-03-11, function=TUTOR, calls=1, failures=0, inputTokens=30, outputTokens=10, costUsd=0.04}");
		assertThat(usage(organizations.create().as(Role.ADMIN), "2026-03-10", "2026-03-11").expectStatus().isOk()
				.expectBody(DAYS).returnResult().getResponseBody()).isEmpty();
	}

	@Test
	void hasta_92_dias_y_solo_el_administrador() {
		TestOrganization school = organizations.create();
		RestTestClient admin = school.as(Role.ADMIN);

		usage(admin, "2026-01-01", "2026-04-02").expectStatus().isOk();
		usage(admin, "2026-01-01", "2026-04-03").expectStatus().isBadRequest();
		usage(admin, "2026-04-02", "2026-04-01").expectStatus().isBadRequest();
		usage(admin, "+999999999-01-01", "+999999999-01-02").expectStatus().isBadRequest();
		usage(admin, "ayer", "2026-04-01").expectStatus().isBadRequest();
		admin.get().uri("/api/v1/ai/usage?from=2026-04-01").exchange().expectStatus().isBadRequest();
		for (Role role : new Role[] {Role.GESTOR, Role.PROFESSOR, Role.STUDENT}) {
			usage(school.as(role), "2026-01-01", "2026-01-02").expectStatus().isForbidden();
		}
	}

	private static RestTestClient.ResponseSpec usage(RestTestClient client, String from, String to) {
		return client.get().uri("/api/v1/ai/usage?from={from}&to={to}", from, to).exchange();
	}
}
