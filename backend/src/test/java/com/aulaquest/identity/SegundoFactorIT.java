package com.aulaquest.identity;

import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.SecretToken;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.SentMails;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import com.aulaquest.testsupport.TestSession;
import com.aulaquest.testsupport.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

import static com.aulaquest.testsupport.TestSession.ACCESS_COOKIE;
import static com.aulaquest.testsupport.TestSession.REFRESH_COOKIE;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * El código por correo al entrar. En los tests está apagado para la instalación (por eso el resto
 * de los tests entra con un solo pedido); acá cada organización lo fuerza para sí misma.
 */
@IntegrationTest
class SegundoFactorIT {

	private static final String INVALID_CODE = "urn:aulaquest:problem:invalid-code";

	private final RestTestClient http;
	private final TestOrganizations organizations;
	private final SentMails mails;
	private final JdbcTemplate jdbc;

	@Autowired
	SegundoFactorIT(RestTestClient http, TestOrganizations organizations, SentMails mails, JdbcTemplate jdbc) {
		this.http = http;
		this.organizations = organizations;
		this.mails = mails;
		this.jdbc = jdbc;
	}

	@Test
	void entrar_pide_el_codigo_del_correo_y_con_el_se_termina_de_entrar_una_sola_vez() {
		TestOrganization escuela = organizations.createWithSecondFactor();
		TestUser admin = escuela.user(Role.ADMIN);

		String challenge = challengeOf(escuela.login(admin.email(), admin.password())
				.expectStatus().isAccepted()
				.expectCookie().doesNotExist(ACCESS_COOKIE)
				.expectCookie().doesNotExist(REFRESH_COOKIE)
				.expectBody()
				.jsonPath("$.maskedEmail").isEqualTo("a***@aulaquest.test")
				.jsonPath("$.expiresAt").isNotEmpty()
				.jsonPath("$.account").doesNotExist());
		String code = mails.lastCodeTo(admin.email());

		// Un SHA-256 sin clave de seis dígitos se invierte probando el millón: en la base no puede estar.
		assertThat(jdbc.queryForObject("select code_hash from identity_login_challenge where id = ?::uuid",
				String.class, challenge)).isNotEqualTo(SecretToken.hash(code));
		assertThat(jdbc.queryForObject("select count(*) from identity_attempt_counter where key_hash = ?",
				Integer.class, SecretToken.hash(admin.email()))).isZero();

		// Tal como lo copia una persona del correo: con un espacio en el medio.
		TestSession session = TestOrganization.sessionIn(verify(challenge, code.substring(0, 3) + " " + code.substring(3))
				.expectStatus().isOk()
				.expectBody()
				.jsonPath("$.account.id").isEqualTo(admin.id().toString())
				.jsonPath("$.organization.slug").isEqualTo(escuela.slug())
				.returnResult());

		http.get().uri("/api/v1/auth/me").cookie(ACCESS_COOKIE, session.accessToken())
				.exchange().expectStatus().isOk();
		verify(challenge, code).expectStatus().isBadRequest().expectBody().jsonPath("$.type").isEqualTo(INVALID_CODE);
	}

	@Test
	void un_codigo_equivocado_uno_vencido_y_un_desafio_inventado_se_responden_igual() {
		TestOrganization escuela = organizations.createWithSecondFactor();
		String challenge = challengeOf(escuela, Role.PROFESSOR);
		String code = mails.lastCodeTo(escuela.user(Role.PROFESSOR).email());

		// El primero, con el desafío todavía abierto: si dijera algo distinto, delataría que sigue vivo.
		RestTestClient.ResponseSpec wrongWhileOpen = verify(challenge, otherThan(code));
		jdbc.update("update identity_login_challenge set expires_at = now() - interval '1 second' where id = ?::uuid",
				challenge);

		for (RestTestClient.ResponseSpec response : new RestTestClient.ResponseSpec[] {
				wrongWhileOpen,
				verify(challenge, otherThan(code)),
				verify(challenge, code),
				verify(UUID.randomUUID().toString(), code),
				verify(challenge, "no es un código")}) {
			response.expectStatus().isBadRequest()
					.expectCookie().doesNotExist(ACCESS_COOKIE)
					.expectBody()
					.jsonPath("$.type").isEqualTo(INVALID_CODE)
					.jsonPath("$.detail").isEqualTo("El código no es correcto o ya venció.");
		}
	}

	@Test
	void al_quinto_codigo_equivocado_el_desafio_muere_aunque_despues_llegue_el_correcto() {
		TestOrganization escuela = organizations.createWithSecondFactor();
		String challenge = challengeOf(escuela, Role.STUDENT);
		String code = mails.lastCodeTo(escuela.user(Role.STUDENT).email());

		for (int i = 0; i < 5; i++) {
			verify(challenge, otherThan(code)).expectStatus().isBadRequest();
		}

		verify(challenge, code).expectStatus().isBadRequest().expectBody().jsonPath("$.type").isEqualTo(INVALID_CODE);
	}

	@Test
	void los_codigos_equivocados_son_cinco_por_hora_para_la_cuenta_y_no_vuelven_con_cada_login() {
		TestOrganization escuela = organizations.createWithSecondFactor();
		String email = escuela.user(Role.ADMIN).email();

		String first = challengeOf(escuela, Role.ADMIN);
		for (int i = 0; i < 3; i++) {
			verify(first, otherThan(mails.lastCodeTo(email))).expectStatus().isBadRequest();
		}
		// Entrar otra vez no trae cinco errores nuevos: con dos más se gastan los de la hora.
		String second = challengeOf(escuela, Role.ADMIN);
		String secondCode = mails.lastCodeTo(email);
		for (int i = 0; i < 2; i++) {
			verify(second, otherThan(secondCode)).expectStatus().isBadRequest();
		}
		verify(second, secondCode).expectStatus().isBadRequest().expectBody().jsonPath("$.type").isEqualTo(INVALID_CODE);

		// Gastados, cada desafío nuevo aguanta un solo error, como en el sistema viejo.
		String third = challengeOf(escuela, Role.ADMIN);
		String thirdCode = mails.lastCodeTo(email);
		verify(third, otherThan(thirdCode)).expectStatus().isBadRequest();
		verify(third, thirdCode).expectStatus().isBadRequest().expectBody().jsonPath("$.type").isEqualTo(INVALID_CODE);
	}

	@Test
	void entrar_con_el_codigo_correcto_le_devuelve_a_la_cuenta_sus_cinco_errores() {
		TestOrganization escuela = organizations.createWithSecondFactor();
		String email = escuela.user(Role.STUDENT).email();

		for (int login = 0; login < 2; login++) {
			String challenge = challengeOf(escuela, Role.STUDENT);
			String code = mails.lastCodeTo(email);
			for (int i = 0; i < 4; i++) {
				verify(challenge, otherThan(code)).expectStatus().isBadRequest();
			}
			verify(challenge, code).expectStatus().isOk();
		}
	}

	@Test
	void pedir_otro_codigo_anula_el_anterior_y_el_sexto_en_quince_minutos_se_frena() {
		TestOrganization escuela = organizations.createWithSecondFactor();
		String email = escuela.user(Role.GESTOR).email();
		String challenge = challengeOf(escuela, Role.GESTOR);
		String first = mails.lastCodeTo(email);

		resend(challenge).expectStatus().isOk().expectBody().jsonPath("$.challengeId").isEqualTo(challenge);
		String second = mails.lastCodeTo(email);
		if (!first.equals(second)) {
			verify(challenge, first).expectStatus().isBadRequest();
		}

		// Con el del login y el de recién van dos; se mandan como mucho cinco.
		for (int i = 0; i < 3; i++) {
			resend(challenge).expectStatus().isOk();
		}
		int sent = mails.countTo(email);
		resend(challenge)
				.expectStatus().isEqualTo(429)
				.expectHeader().exists("Retry-After")
				.expectBody().jsonPath("$.type").isEqualTo("urn:aulaquest:problem:too-many-attempts");
		assertThat(mails.countTo(email)).isEqualTo(sent);

		// El freno es a mandar correos: el último código que llegó sigue sirviendo.
		verify(challenge, mails.lastCodeTo(email)).expectStatus().isOk();
	}

	@Test
	void con_la_clave_equivocada_o_la_cuenta_suspendida_no_sale_ningun_correo() {
		TestOrganization escuela = organizations.createWithSecondFactor();
		TestUser alumno = escuela.user(Role.STUDENT);
		int before = mails.countTo(alumno.email());

		escuela.login(alumno.email(), "otra clave distinta").expectStatus().isUnauthorized();
		jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", alumno.id());
		escuela.login(alumno.email(), alumno.password()).expectStatus().isForbidden();

		assertThat(mails.countTo(alumno.email())).isEqualTo(before);
	}

	@Test
	void si_suspenden_la_cuenta_entre_la_clave_y_el_codigo_no_entra_ni_recibe_otro() {
		TestOrganization escuela = organizations.createWithSecondFactor();
		TestUser docente = escuela.user(Role.PROFESSOR);
		String challenge = challengeOf(escuela, Role.PROFESSOR);
		String code = mails.lastCodeTo(docente.email());
		int sent = mails.countTo(docente.email());

		jdbc.update("update identity_account set status = 'SUSPENDED' where id = ?", docente.id());

		resend(challenge).expectStatus().isBadRequest().expectBody().jsonPath("$.type").isEqualTo(INVALID_CODE);
		assertThat(mails.countTo(docente.email())).isEqualTo(sent);
		verify(challenge, code)
				.expectStatus().isBadRequest()
				.expectCookie().doesNotExist(ACCESS_COOKIE)
				.expectBody().jsonPath("$.type").isEqualTo(INVALID_CODE);
	}

	/** Entra con la clave y devuelve el id del desafío que queda esperando el código. */
	private static String challengeOf(TestOrganization organization, Role role) {
		TestUser user = organization.user(role);
		return challengeOf(organization.login(user.email(), user.password()).expectStatus().isAccepted().expectBody());
	}

	private static String challengeOf(RestTestClient.BodyContentSpec body) {
		String[] id = new String[1];
		body.jsonPath("$.challengeId").value(String.class, value -> id[0] = value);
		return id[0];
	}

	private RestTestClient.ResponseSpec verify(String challengeId, String code) {
		return http.post().uri("/api/v1/auth/2fa/verify")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("challengeId", challengeId, "code", code))
				.exchange();
	}

	private RestTestClient.ResponseSpec resend(String challengeId) {
		return http.post().uri("/api/v1/auth/2fa/resend")
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("challengeId", challengeId))
				.exchange();
	}

	/** Un código de seis dígitos que seguro no es ese. */
	private static String otherThan(String code) {
		return code.equals("000000") ? "000001" : "000000";
	}
}
