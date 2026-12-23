package com.aulaquest.identity;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.aulaquest.identity.application.FirstAdminService;
import com.aulaquest.identity.application.FirstAdminService.FirstAdmin;
import com.aulaquest.identity.application.FirstAdminService.Outcome;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.infrastructure.FirstAdminCommand;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** La organización y su primer administrador, como los da de alta el comando del servidor. */
@IntegrationTest
class PrimerAdministradorIT {

	private static final String PASSWORD = "una clave elegida por mi";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final SentMails mails;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final FirstAdminService firstAdmins;
	private final ApplicationContext context;

	@Autowired
	PrimerAdministradorIT(RestTestClient http, TestOrganizations organizations, SentMails mails, JdbcTemplate jdbc,
			PlatformTransactionManager transactions, FirstAdminService firstAdmins, ApplicationContext context) {
		this.http = http;
		this.organizations = organizations;
		this.mails = mails;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
		this.firstAdmins = firstAdmins;
		this.context = context;
	}

	@Test
	void el_comando_crea_organizacion_y_administrador_y_el_enlace_solo_va_a_la_salida() {
		String slug = slug();
		String email = "primera@" + slug + ".test";
		ListAppender<ILoggingEvent> log = new ListAppender<>();
		Run run = logged(log, () -> command(slug, "Escuela N.º 4 \"" + slug + "\"", email));

		assertThat(run.code()).isZero();
		assertThat(run.output()).contains("Organización " + slug + ": creada.", "Administrador creado",
				"Correo: queda en la bandeja", mails.lastLinkTo(email));
		assertThat(mails.lastTo(email).text()).contains("Escuela N.º 4 \"" + slug + "\"");
		String token = mails.lastTokenTo(email);
		assertThat(log.list)
				.noneMatch(event -> (event.getFormattedMessage() + event.getThrowableProxy()).contains(token));
		assertThat(jdbc.queryForObject("select status from identity_account where email = ?", String.class, email))
				.isEqualTo("PENDING_EMAIL");

		activate(token).expectStatus().isNoContent();
		http.post().uri("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("organization", slug, "email", email, "password", PASSWORD)).exchange()
				.expectStatus().isOk().expectBody().jsonPath("$.account.role").isEqualTo("ADMIN");
	}

	@Test
	void sin_los_parametros_o_con_uno_rechazado_termina_con_codigo_1_y_no_crea_nada() {
		String slug = slug();

		Run missing = run("--" + FirstAdminCommand.PREFIX + "organization=" + slug);
		assertThat(missing.code()).isOne();
		assertThat(missing.output()).contains("Faltan: --aulaquest.identity.first-admin.name "
				+ "--aulaquest.identity.first-admin.email --aulaquest.identity.first-admin.first-names "
				+ "--aulaquest.identity.first-admin.last-names");

		for (Run rejected : List.of(command(slug, "http://" + slug, "a@" + slug + ".test"),
				command(slug, "Escuela " + slug, "sin arroba"))) {
			assertThat(rejected.code()).isOne();
			assertThat(rejected.output()).contains("No se creó ningún administrador.").doesNotContain("token=");
		}
		assertThatThrownBy(() -> firstAdmins.create(slug, "Escuela " + slug, "a@" + slug + ".test", "http://x", "Z"))
				.isInstanceOf(ProblemException.class);
		assertThat(organizationsWith(slug)).isZero();
	}

	/** El nombre no se puede cambiar después: ante la duda, no se crea nada. */
	@Test
	void con_un_parametro_repetido_no_crea_nada_y_dice_cual() {
		String slug = slug();
		String prefix = "--" + FirstAdminCommand.PREFIX;

		Run repeated = run(prefix + "organization=" + slug, prefix + "name=Escuela " + slug, prefix + "name=Otra",
				prefix + "email=a@" + slug + ".test", prefix + "first-names=Primera", prefix + "last-names=Persona");

		assertThat(repeated.code()).isOne();
		assertThat(repeated.output()).contains("más de una vez: " + prefix + "name").doesNotContain("token=");
		assertThat(organizationsWith(slug)).isZero();
	}

	@Test
	void en_la_aplicacion_levantada_no_esta_el_comando() {
		assertThat(context.getBeansOfType(ApplicationRunner.class)).doesNotContainKey("firstAdminRunner");
		assertThat(context.containsBean("noHttpPort")).isFalse();
	}

	@ParameterizedTest
	@ValueSource(strings = {"ACTIVE", "SUSPENDED", "organizacion-suspendida", "otro-nombre", "correo-de-docente",
			"correo-de-gestor", "correo-de-alumno", "dominio"})
	void cuando_no_corresponde_falla_y_no_cambia_nada(String reason) {
		TestOrganization escuela = organizations.create();
		String name = "Organización " + escuela.slug();
		String email = "nueva@" + escuela.slug() + ".test";
		if (reason.equals("dominio")) {
			escuela.as(Role.ADMIN).put().uri("/api/v1/administration/parameters/PAR-26")
					.contentType(MediaType.APPLICATION_JSON).body(Map.of("value", List.of("otra.test"))).exchange()
					.expectStatus().isOk();
		}
		if (reason.equals("SUSPENDED")) {
			jdbc.update("update identity_account set status = 'SUSPENDED' where organization_id = ? and role = 'ADMIN'",
					escuela.id());
		} else if (!reason.equals("ACTIVE")) {
			// Sin administrador activo ni suspendido: lo que frena es lo otro.
			jdbc.update("update identity_account set status = 'DEACTIVATED', deactivated_at = now() "
					+ "where organization_id = ? and role = 'ADMIN'", escuela.id());
		}
		if (reason.equals("organizacion-suspendida")) {
			jdbc.update("update identity_organization set status = 'SUSPENDED' where id = ?", escuela.id());
		} else if (reason.equals("otro-nombre")) {
			name = "Otra " + escuela.slug();
		} else if (reason.startsWith("correo-de-")) {
			Role role = Map.of("correo-de-docente", Role.PROFESSOR, "correo-de-gestor", Role.GESTOR,
					"correo-de-alumno", Role.STUDENT).get(reason);
			email = jdbc.queryForObject("select email from identity_account where id = ?", String.class,
					escuela.user(role).id());
		}
		List<Map<String, Object>> before = snapshot(escuela.id());
		// Las organizaciones de prueba repiten los emails: se compara, no se espera cero.
		int sent = mails.countTo(email);

		Run run = command(escuela.slug(), name, email);

		assertThat(run.code()).isOne();
		String expected = reason.startsWith("correo-de-") ? "Ese correo ya es de una cuenta" : Map.of(
				"ACTIVE", "La organización ya tiene un administrador",
				"SUSPENDED", "La organización ya tiene un administrador",
				"organizacion-suspendida", "La organización está suspendida",
				"otro-nombre", "La organización " + escuela.slug() + " ya existe con otro nombre",
				"dominio", "El correo no es de un dominio permitido").get(reason);
		assertThat(run.output()).contains("No se creó ningún administrador. " + expected);
		assertThat(snapshot(escuela.id())).isEqualTo(before);
		assertThat(mails.countTo(email)).isEqualTo(sent);
	}

	/** Lo normal después de invitar a un segundo: hay un pendiente, y eso no habilita nada. */
	@ParameterizedTest
	@ValueSource(strings = {"ACTIVE", "SUSPENDED"})
	void con_un_administrador_activo_o_suspendido_y_otro_pendiente_no_cambia_nada(String status) {
		TestOrganization escuela = organizations.create();
		String pending = invitedAdmin(escuela, "pendiente");
		jdbc.update("update identity_account set status = ? where id = ?", status, escuela.user(Role.ADMIN).id());
		List<Map<String, Object>> before = snapshot(escuela.id());

		for (String email : List.of(pending, "nueva@" + escuela.slug() + ".test")) {
			Run run = command(escuela.slug(), "Organización " + escuela.slug(), email);

			assertThat(run.code()).isOne();
			assertThat(run.output()).contains("ya tiene un administrador activo o suspendido");
		}
		assertThat(snapshot(escuela.id())).isEqualTo(before);
	}

	@Test
	void anula_a_todos_los_pendientes_y_dice_a_que_correos() {
		TestOrganization escuela = organizations.create();
		String first = invitedAdmin(escuela, "primero");
		String second = invitedAdmin(escuela, "segundo");
		List<String> tokens = List.of(mails.lastTokenTo(first), mails.lastTokenTo(second));
		jdbc.update("update identity_account set status = 'DEACTIVATED', deactivated_at = now() where id = ?",
				escuela.user(Role.ADMIN).id());
		String email = "nueva@" + escuela.slug() + ".test";

		ListAppender<ILoggingEvent> log = new ListAppender<>();
		Run run = logged(log, () -> command(escuela.slug(), "Organización " + escuela.slug(), email));

		assertThat(run.code()).isZero();
		assertThat(log.list).as("los correos anulados van solo a la salida")
				.noneMatch(event -> (event.getFormattedMessage() + event.getThrowableProxy()).contains(first));
		assertThat(run.output().lines().filter(line -> line.startsWith("Se anuló la invitación pendiente a: ")))
				.singleElement().asString().contains(first, second);
		assertOneLiveAdmin(escuela.slug(), email);
		tokens.forEach(token -> expectInvalidLink(activate(token)));
	}

	private String invitedAdmin(TestOrganization organization, String name) {
		String email = name + "@" + organization.slug() + ".test";
		organization.as(Role.ADMIN).post().uri("/api/v1/accounts/invitations").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("email", email, "firstNames", "Persona", "lastNames", "Invitada", "role", "ADMIN"))
				.exchange().expectStatus().isCreated();
		return email;
	}

	@Test
	void el_nombre_de_otra_organizacion_no_sirve_para_una_nueva() {
		TestOrganization escuela = organizations.create();
		String slug = slug();

		assertThatThrownBy(() -> create(slug, "Organización " + escuela.slug(), "a@" + slug + ".test"))
				.isInstanceOf(ProblemException.class).hasMessageContaining("otra organización con ese nombre");
		assertThat(organizationsWith(slug)).isZero();
	}

	@Test
	void repetir_con_el_mismo_correo_renueva_el_enlace_y_con_otro_anula_al_pendiente() {
		String slug = slug();
		String typo = "direccoin@" + slug + ".test";
		FirstAdmin first = create(slug, "Escuela " + slug, typo);
		assertThat(first.outcome()).isEqualTo(Outcome.CREATED);
		assertThat(first.toString()).doesNotContain("token");

		Run again = command(slug, "Escuela " + slug, typo.toUpperCase());

		assertThat(again.code()).isZero();
		assertThat(again.output()).contains("ya existía", "ya estaba pendiente");
		assertThat(mails.countTo(typo)).isEqualTo(2);
		expectInvalidLink(activate(first.link().split("token=")[1]));
		String reissued = mails.lastTokenTo(typo);

		String right = "direccion@" + slug + ".test";
		FirstAdmin replacement = create(slug, "Escuela " + slug, right);

		assertThat(replacement.outcome()).isEqualTo(Outcome.PENDING_REPLACED);
		expectInvalidLink(activate(reissued));
		assertOneLiveAdmin(slug, right);
		activate(mails.lastTokenTo(right)).expectStatus().isNoContent();
		assertThatThrownBy(() -> create(slug, "Escuela " + slug, right)).isInstanceOf(ProblemException.class);
	}

	@Test
	void el_nombre_mas_largo_y_el_correo_mas_largo_entran() {
		String slug = slug();
		String name = ("Escuela " + slug + " " + "a".repeat(160)).substring(0, 160);
		String domain = "@" + "d".repeat(236) + ".test";
		String email = "a".repeat(255 - domain.length()) + domain;

		assertThat(create(slug, "  " + name + "  ", email).email()).hasSize(255);

		assertThat(jdbc.queryForObject("select name from identity_organization where slug = ?", String.class, slug))
				.isEqualTo(name).hasSize(160);
	}

	/** Las dos ven que la organización no existe: la fila sin confirmar de un tercero las frena al insertar. */
	@Test
	void dos_altas_a_la_vez_de_una_organizacion_nueva_dejan_una_sola() throws Exception {
		String slug = slug();

		List<FirstAdmin> results = atTheSameTime(() -> jdbc.update("insert into identity_organization "
				+ "(id, version, slug, name, status, created_at) values (gen_random_uuid(), 0, ?, ?, 'ACTIVE', now())",
				slug, "Escuela " + slug), true,
				List.of(() -> create(slug, "Escuela " + slug, "una@" + slug + ".test"),
						() -> create(slug, "Escuela " + slug, "dos@" + slug + ".test")));

		assertThat(organizationsWith(slug)).isOne();
		assertThat(results).extracting(FirstAdmin::organizationCreated).containsExactlyInAnyOrder(true, false);
		assertThat(results).extracting(FirstAdmin::outcome)
				.containsExactlyInAnyOrder(Outcome.CREATED, Outcome.PENDING_REPLACED);
		assertOneLiveAdmin(slug, null);
	}

	@Test
	void dos_altas_a_la_vez_de_una_organizacion_que_ya_esta_se_deciden_de_a_una() throws Exception {
		String slug = slug();
		create(slug, "Escuela " + slug, "antes@" + slug + ".test");

		List<FirstAdmin> results = atTheSameTime(
				() -> jdbc.queryForList("select id from identity_organization where slug = ? for update", slug), false,
				List.of(() -> create(slug, "Escuela " + slug, "una@" + slug + ".test"),
						() -> create(slug, "Escuela " + slug, "dos@" + slug + ".test")));

		assertThat(results).extracting(FirstAdmin::outcome).containsOnly(Outcome.PENDING_REPLACED);
		assertOneLiveAdmin(slug, null);
	}

	/** El enlace pendiente se está usando: el comando espera la cuenta y, al tenerla, ya está activa. */
	@Test
	void si_el_pendiente_se_activa_mientras_tanto_el_comando_no_lo_anula() {
		String slug = slug();
		String email = "antes@" + slug + ".test";
		create(slug, "Escuela " + slug, email);

		assertThatThrownBy(() -> atTheSameTime(
				() -> jdbc.update("update identity_account set status = 'ACTIVE' where email = ?", email), false,
				List.of(() -> create(slug, "Escuela " + slug, "otra@" + slug + ".test"))))
				.hasCauseInstanceOf(ProblemException.class);
		assertOneLiveAdmin(slug, email);
	}

	/**
	 * "Olvidé mi clave" toma la cuenta e inserta un enlace de la organización mientras el comando, con la
	 * organización tomada, espera esa cuenta. Con un bloqueo que frenara los insert sería un abrazo mortal.
	 */
	@Test
	void no_se_traba_con_la_persona_que_pide_su_enlace_a_la_vez() throws Exception {
		String slug = slug();
		String email = "antes@" + slug + ".test";
		create(slug, "Escuela " + slug, email);

		List<Object> results = atTheSameTime(
				() -> jdbc.queryForList("select id from identity_account where email = ? for update", email), false,
				List.of(() -> http.post().uri("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
						.body(Map.of("organization", slug, "email", email)).exchange()
						.returnResult(Void.class).getStatus().value(),
						() -> create(slug, "Escuela " + slug, email).outcome()));

		assertThat(results).containsExactly(204, Outcome.LINK_REISSUED);
		assertOneLiveAdmin(slug, email);
	}

	private void assertOneLiveAdmin(String slug, String email) {
		List<String> live = jdbc.queryForList("select a.email from identity_account a join identity_organization o "
				+ "on o.id = a.organization_id where o.slug = ? and a.deactivated_at is null and a.role = 'ADMIN'",
				String.class, slug);
		assertThat(live).hasSize(1);
		if (email != null) {
			assertThat(live).containsExactly(email);
		}
		assertThat(jdbc.queryForObject("select count(*) from identity_one_time_token t join identity_organization o "
				+ "on o.id = t.organization_id where o.slug = ? and t.used_at is null", Integer.class, slug)).isOne();
	}

	/**
	 * Toma filas en una transacción propia, larga los pedidos de a uno esperando que cada uno quede frenado, y suelta.
	 *
	 * @param rollback si lo que tomó se deshace al soltar
	 */
	private <T> List<T> atTheSameTime(Runnable take, boolean rollback, List<Supplier<T>> requests) throws Exception {
		ExecutorService threads = Executors.newFixedThreadPool(requests.size() + 1);
		CountDownLatch taken = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		try {
			Future<?> holder = threads.submit(() -> transaction.executeWithoutResult(tx -> {
				take.run();
				taken.countDown();
				try {
					release.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
				if (rollback) {
					tx.setRollbackOnly();
				}
			}));
			assertThat(taken.await(10, TimeUnit.SECONDS)).isTrue();
			List<Future<T>> responses = new ArrayList<>();
			for (Supplier<T> request : requests) {
				responses.add(threads.submit(request::get));
				awaitWaiting(responses.size(), responses.getLast());
			}
			release.countDown();
			holder.get(10, TimeUnit.SECONDS);
			List<T> results = new ArrayList<>();
			for (Future<T> response : responses) {
				results.add(response.get(20, TimeUnit.SECONDS));
			}
			return results;
		} finally {
			release.countDown();
			threads.shutdownNow();
		}
	}

	/** Hasta que haya tantas conexiones de la base de este contexto esperando una fila, o el último ya terminó. */
	private void awaitWaiting(int requests, Future<?> last) throws InterruptedException {
		for (int i = 0; i < 200 && waiting() < requests && !last.isDone(); i++) {
			Thread.sleep(25);
		}
		assertThat(waiting()).as("pedidos esperando una fila").isEqualTo(requests);
	}

	private int waiting() {
		return jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
				+ " and wait_event_type = 'Lock' and query ilike '%identity%'", Integer.class);
	}

	private record Run(int code, String output) { }

	private Run command(String slug, String name, String email) {
		String prefix = "--" + FirstAdminCommand.PREFIX;
		return run(prefix + "organization=" + slug, prefix + "name=" + name, prefix + "email=" + email,
				prefix + "first-names=Primera", prefix + "last-names=Persona");
	}

	/** Con el log de todo, y todos los niveles de lo propio: un log.debug también cuenta. */
	private static Run logged(ListAppender<ILoggingEvent> log, Supplier<Run> action) {
		log.start();
		Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
		root.addAppender(log);
		Logger own = (Logger) LoggerFactory.getLogger("com.aulaquest");
		Level level = own.getLevel();
		own.setLevel(Level.ALL);
		try {
			return action.get();
		} finally {
			own.setLevel(level);
			root.detachAppender(log);
		}
	}

	private Run run(String... arguments) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		int code = new FirstAdminCommand(firstAdmins).execute(new DefaultApplicationArguments(arguments),
				new PrintStream(bytes, true, StandardCharsets.UTF_8));
		return new Run(code, bytes.toString(StandardCharsets.UTF_8));
	}

	private FirstAdmin create(String slug, String name, String email) {
		return firstAdmins.create(slug, name, email, "Primera", "Persona");
	}

	private static String slug() {
		return "alta-" + UUID.randomUUID().toString().substring(0, 13);
	}

	private int organizationsWith(String slug) {
		return jdbc.queryForObject("select count(*) from identity_organization where slug = ?", Integer.class, slug);
	}

	private List<Map<String, Object>> snapshot(UUID organization) {
		return jdbc.queryForList("select 'o' as t, name || status as v from identity_organization where id = ? "
				+ "union all select 'a', id || email || status || version from identity_account where organization_id = ? "
				+ "union all select 't', id::text from identity_one_time_token where organization_id = ? order by 1, 2",
				organization, organization, organization);
	}

	private RestTestClient.ResponseSpec activate(String token) {
		return http.post().uri("/api/v1/auth/activation").contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("token", token, "password", PASSWORD)).exchange();
	}

	private static void expectInvalidLink(RestTestClient.ResponseSpec response) {
		response.expectStatus().isBadRequest().expectBody().jsonPath("$.type")
				.isEqualTo("urn:aulaquest:problem:invalid-link");
	}
}
