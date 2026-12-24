package com.aulaquest.identity;

import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Map;

import com.aulaquest.identity.application.SessionService;
import com.aulaquest.identity.application.SessionView;
import com.aulaquest.identity.application.TermsSettings;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.port.TermsVersions;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.identity.AceptarTerminosIT.accept;
import static com.aulaquest.identity.PublicarTerminosIT.body;
import static com.aulaquest.identity.PublicarTerminosIT.publish;
import static com.aulaquest.identity.PublicarTerminosIT.save;
import static org.assertj.core.api.Assertions.assertThat;

/** El freno a quien ya estaba: criterios 9, 12, 13 y 16. */
@IntegrationTest
class FrenoDeTerminosIT {

	private static final String PASSWORD = "otra clave larga y nueva";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final JdbcTemplate jdbc;

	@Autowired
	FrenoDeTerminosIT(RestTestClient http, TestOrganizations organizations, JdbcTemplate jdbc) {
		this.http = http;
		this.organizations = organizations;
		this.jdbc = jdbc;
	}

	@Test
	void dentro_del_plazo_usa_todo_vencido_queda_frenado_y_al_aceptar_sigue_con_la_misma_sesion() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		assertThat(me(docente)).doesNotContainKey("terms");
		publishText(admin, "Texto de prueba", null);

		// Al día 14 de 15.
		deadline(escuela, 1, "1 day");
		use(docente).expectStatus().isOk();
		assertThat(terms(docente)).containsEntry("version", 1).containsEntry("blocking", false)
				.containsKey("requiredFrom");
		assertThat(body(escuela.login(escuela.user(Role.PROFESSOR).email(), escuela.user(Role.PROFESSOR).password())
				.expectStatus().isOk())).doesNotContainKey("terms");

		deadline(escuela, 1, "-1 second");
		blocked(use(docente));
		assertThat(terms(docente)).containsEntry("blocking", true);

		accept(docente, 1).expectStatus().isNoContent();
		use(docente).expectStatus().isOk();
		assertThat(me(docente)).doesNotContainKey("terms");
	}

	@Test
	void publicar_otra_no_perdona_la_anterior_y_vale_la_fecha_mas_cercana() {
		TestOrganization escuela = organizations.create();
		RestTestClient admin = escuela.as(Role.ADMIN);
		RestTestClient soloLaUno = escuela.as(Role.PROFESSOR);
		RestTestClient hastaLaDos = escuela.as(Role.GESTOR);
		RestTestClient hastaLaTres = escuela.as(Role.STUDENT);
		publishText(admin, "Texto de prueba uno", null);
		accept(soloLaUno, 1).expectStatus().isNoContent();
		publishText(admin, "Texto de prueba dos", "Cambia el dos");
		accept(hastaLaDos, 2).expectStatus().isNoContent();
		publishText(admin, "Texto de prueba tres", "Cambia el tres");
		accept(hastaLaTres, 3).expectStatus().isNoContent();

		deadline(escuela, 2, "-1 day");
		deadline(escuela, 3, "10 days");
		blocked(use(soloLaUno));
		use(hastaLaDos).expectStatus().isOk();
		use(hastaLaTres).expectStatus().isOk();

		deadline(escuela, 2, "3 days");
		deadline(escuela, 3, "15 days");
		assertThat(terms(soloLaUno)).containsEntry("version", 3).containsEntry("requiredFrom", requiredFrom(escuela, 2));
		assertThat(terms(hastaLaDos)).containsEntry("version", 3).containsEntry("requiredFrom", requiredFrom(escuela, 3));
		assertThat(me(hastaLaTres)).doesNotContainKey("terms");
	}

	@Test
	void con_la_clave_inicial_primero_se_cambia_la_clave_y_despues_se_acepta() {
		TestOrganization escuela = organizations.create();
		publishText(escuela.as(Role.ADMIN), "Texto de prueba", null);
		RestTestClient docente = escuela.as(Role.PROFESSOR);
		jdbc.update("update identity_account set must_change_password = true where id = ?",
				escuela.user(Role.PROFESSOR).id());
		deadline(escuela, 1, "-1 day");

		problem(use(docente), "password-change-required");
		problem(accept(docente, 1), "password-change-required");
		docente.post().uri("/api/v1/auth/password/change").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("currentPassword", escuela.user(Role.PROFESSOR).password(), "newPassword", PASSWORD))
				.exchange().expectStatus().isNoContent();

		TestSession session = TestOrganization.sessionIn(escuela
				.login(escuela.user(Role.PROFESSOR).email(), PASSWORD).expectStatus().isOk().returnResult());
		RestTestClient again = http.mutate().defaultCookie(TestSession.ACCESS_COOKIE, session.accessToken()).build();
		blocked(use(again));
		accept(again, 1).expectStatus().isNoContent();
		use(again).expectStatus().isOk();
	}

	/**
	 * El servicio se arma a mano con la llave apagada, porque otra configuración sería otro arranque de Spring; y por
	 * reflexión, porque algunas de sus partes no son públicas.
	 */
	@Test
	void con_la_exigencia_apagada_nadie_queda_frenado_y_al_prenderla_rige_de_nuevo(
			@Autowired ApplicationContext context) throws ReflectiveOperationException {
		TestOrganization escuela = organizations.create();
		publishText(escuela.as(Role.ADMIN), "Texto de prueba", null);
		TestSession session = escuela.signIn(Role.PROFESSOR);
		deadline(escuela, 1, "-1 day");
		SessionService off = service(context, false, null);

		assertThat(off.authenticate(session.accessToken()).orElseThrow().user().termsPending()).isFalse();

		blocked(use(escuela.as(Role.PROFESSOR)));
	}

	/** La consulta falla de verdad, contra la base: la transacción en la que corre queda inservible. */
	@Test
	void si_la_consulta_de_los_terminos_falla_los_datos_propios_salen_sin_ese_dato(
			@Autowired ApplicationContext context) throws ReflectiveOperationException {
		TestOrganization escuela = organizations.create();
		publishText(escuela.as(Role.ADMIN), "Texto de prueba", null);
		TestSession session = escuela.signIn(Role.PROFESSOR);
		TermsVersions broken = (TermsVersions) Proxy.newProxyInstance(TermsVersions.class.getClassLoader(),
				new Class<?>[] { TermsVersions.class },
				(proxy, method, arguments) -> jdbc.queryForList("select * from tabla_que_no_existe"));
		SessionService off = service(context, false, broken);
		AuthenticatedUser user = off.authenticate(session.accessToken()).orElseThrow().user();

		assertThat(me(escuela.as(Role.PROFESSOR))).containsKey("terms");
		SessionView view = TenantScope.call(escuela.id(), () -> off.current(user));

		assertThat(view.account().id()).isEqualTo(escuela.user(Role.PROFESSOR).id());
		assertThat(view.terms()).isNull();
	}

	private static SessionService service(ApplicationContext context, boolean enforced, TermsVersions versions)
			throws ReflectiveOperationException {
		Constructor<?> constructor = SessionService.class.getConstructors()[0];
		Object[] parts = Arrays.stream(constructor.getParameterTypes()).map(type -> {
			if (type == TermsSettings.class) {
				return new TermsSettings(enforced);
			}
			return type == TermsVersions.class && versions != null ? versions : context.getBean(type);
		}).toArray();
		return (SessionService) constructor.newInstance(parts);
	}

	/** Algo de la aplicación que cualquiera con sesión puede usar. */
	private static RestTestClient.ResponseSpec use(RestTestClient client) {
		return client.get().uri("/api/v1/notifications").exchange();
	}

	private static void blocked(RestTestClient.ResponseSpec response) {
		problem(response, "terms-not-accepted");
	}

	private static void problem(RestTestClient.ResponseSpec response, String type) {
		response.expectStatus().isForbidden().expectBody().jsonPath("$.type")
				.isEqualTo("urn:aulaquest:problem:" + type);
	}

	private static Map<String, Object> me(RestTestClient client) {
		return body(client.get().uri("/api/v1/auth/me").exchange().expectStatus().isOk());
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> terms(RestTestClient client) {
		return (Map<String, Object>) me(client).get("terms");
	}

	/** Mueve el plazo de una versión publicada: esperar los días no se puede. */
	private void deadline(TestOrganization organization, int number, String fromNow) {
		jdbc.update("update identity_terms_version set published_at = now() - interval '100 days', "
				+ "required_from = date_trunc('second', now()) + cast(? as interval) "
				+ "where organization_id = ? and number = ?", fromNow, organization.id(), number);
	}

	private String requiredFrom(TestOrganization organization, int number) {
		return jdbc.queryForObject("select required_from from identity_terms_version where organization_id = ? "
				+ "and number = ?", java.sql.Timestamp.class, organization.id(), number).toInstant().toString();
	}

	private static void publishText(RestTestClient admin, String content, String summary) {
		publish(admin, body(save(admin, null, null, content, summary).expectStatus().isOk()), null)
				.expectStatus().isCreated();
	}
}
