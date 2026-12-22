package com.aulaquest.notifications;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.aulaquest.challenges.Desafios;
import com.aulaquest.challenges.DesafiosIT;
import com.aulaquest.challenges.spi.ChallengeDirectory;
import com.aulaquest.challenges.spi.ChallengeKind;
import com.aulaquest.challenges.spi.ChallengeStatus;
import com.aulaquest.challenges.spi.ChallengeSummary;
import com.aulaquest.challenges.spi.event.ChallengePublished;
import com.aulaquest.identity.application.AccountService;
import com.aulaquest.notifications.application.Inbox;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lo que vale para todos los oyentes (criterios 11 a 15): el mismo evento dos veces deja un solo aviso, uno que
 * falla no cambia lo que respondió el pedido que lo causó, deshacer la operación borra el aviso, los textos largos
 * se cortan para entrar y un título con HTML queda como texto.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
public class AvisosIT {

	private final TestOrganizations organizations;
	private final Desafios desafios;
	private final Avisos avisos;
	private final JdbcTemplate jdbc;
	private final DesafiosIT.Contenido contenido;
	private final Directorio directorio;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;

	@Autowired
	AvisosIT(TestOrganizations organizations, AccountService accounts, RestTestClient http, Inbox inbox,
			JdbcTemplate jdbc, DesafiosIT.Contenido contenido, Directorio directorio, ApplicationEventPublisher events,
			PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.desafios = new Desafios(accounts, http);
		this.avisos = new Avisos(inbox, jdbc);
		this.jdbc = jdbc;
		this.contenido = contenido;
		this.directorio = directorio;
		this.events = events;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Criterio 11. */
	@Test
	void el_mismo_evento_publicado_dos_veces_deja_un_solo_aviso_por_alumno(CapturedOutput output) {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");
		UUID desafio = desafioFalso(curso, "Matrices");

		publicar(escuela, evento(curso, desafio), false);
		publicar(escuela, evento(curso, desafio), false);

		assertThat(avisos.cuantos(curso.ana().id())).isEqualTo(1);
		assertThat(avisos.cuantos(curso.beto().id())).isEqualTo(1);
		// Un alumno que se suma después recibe el suyo con el siguiente evento, y los de antes no se repiten.
		publicar(escuela, evento(curso, desafio), false);
		assertThat(avisos.cuantos(curso.ana().id())).isEqualTo(1);
		// Repetido de a uno, el evento no choca contra el único (se saltea a quien ya tiene el aviso): no hay error de
		// la base que Hibernate escriba en el log con los valores del aviso. Eso pasa solo en la carrera del test que
		// sigue (plan.md, "Riesgos").
		assertThat(output).doesNotContain("org.hibernate.orm.jdbc.error").doesNotContain("Batch entry");
	}

	/**
	 * Criterio 11 con dos publicaciones del mismo evento a la vez: una choca contra el único y se rehace. Ese choque
	 * lo escribe Hibernate en WARN ({@code org.hibernate.orm.jdbc.error}) con los valores de la tanda, título y cuerpo
	 * del aviso incluidos: lo arma pgjdbc y pasa igual en la app. Es de toda la aplicación y está pendiente del dueño
	 * ({@code plan.md}, "Riesgos").
	 */
	@Test
	void dos_publicaciones_a_la_vez_del_mismo_evento_dejan_un_solo_aviso_y_ninguna_falla(CapturedOutput output)
			throws Exception {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");
		UUID desafio = desafioFalso(curso, "Matrices");
		ExecutorService threads = Executors.newFixedThreadPool(2);
		try {
			CountDownLatch go = new CountDownLatch(1);
			List<Future<?>> publicaciones = List.of(
					threads.submit(() -> { esperar(go); publicar(escuela, evento(curso, desafio), false); }),
					threads.submit(() -> { esperar(go); publicar(escuela, evento(curso, desafio), false); }));
			go.countDown();
			for (Future<?> publicacion : publicaciones) {
				publicacion.get(30, TimeUnit.SECONDS);
			}
		} finally {
			threads.shutdownNow();
		}

		assertThat(avisos.cuantos(curso.ana().id())).isEqualTo(1);
		assertThat(avisos.cuantos(curso.beto().id())).isEqualTo(1);
		assertThat(output).doesNotContain("notifications no pudo avisar por ChallengePublished challenge=" + desafio);
	}

	/** Criterio 12: un dato que no se puede leer no rompe al docente que publicó, y el fallo queda en el log. */
	@Test
	void si_el_oyente_falla_el_pedido_responde_lo_mismo_y_lo_guardado_queda_guardado(CapturedOutput output) {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");
		UUID roto = Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of("title", "Roto"));
		UUID sano = Desafios.crear(curso.docente(), curso.cohorte().id(), Map.of("title", "Sano"));
		contenido.programar(roto);
		contenido.programar(sano);
		directorio.fallar(roto);

		Map<String, Object> conFalla = Desafios.body(Desafios.publicar(curso.docente(), roto).expectStatus().isOk());
		Map<String, Object> sinFalla = Desafios.body(Desafios.publicar(curso.docente(), sano).expectStatus().isOk());

		assertThat(conFalla.get("status")).as("responde lo mismo que sin el oyente").isEqualTo(sinFalla.get("status"))
				.isEqualTo("PUBLISHED");
		assertThat(jdbc.queryForObject("select status from challenges_challenge where id = ?", String.class, roto))
				.as("lo que guardó queda guardado").isEqualTo("PUBLISHED");
		assertThat(output).contains("notifications no pudo avisar por ChallengePublished challenge=" + roto + " cohort="
				+ curso.cohorte().id()).doesNotContain("ChallengePublished challenge=" + sano);
		// El oyente atrapa todo: Spring no llega a ver una excepción (si la viera, la registraría él, con el mensaje
		// y la traza del error, que pueden traer texto de un usuario). Y el oyente tampoco los escribe: su línea lleva
		// el tipo de evento, los ids y la clase del error, nada más.
		assertThat(output).doesNotContain("TransactionSynchronization.afterCompletion threw exception");
		assertThat(output).contains("java.lang.IllegalStateException").doesNotContain("Un directorio de prueba que falla")
				.doesNotContain("AvisosIT$Directorio.find");
		assertThat(avisos.de(curso.ana().id())).extracting(aviso -> aviso.get("reference_id")).containsExactly(sano);
	}

	/** Criterio 13. */
	@Test
	void si_la_operacion_se_deshace_no_hay_aviso() {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");
		UUID desafio = desafioFalso(curso, "Matrices");

		publicar(escuela, evento(curso, desafio), true);

		assertThat(avisos.cuantos(curso.ana().id())).isZero();
		assertThat(avisos.cuantos(curso.beto().id())).isZero();
		// Con el commit, el mismo evento sí avisa: el cero de arriba es por el rollback.
		publicar(escuela, evento(curso, desafio), false);
		assertThat(avisos.cuantos(curso.ana().id())).isEqualTo(1);
	}

	/**
	 * Criterio 14: títulos y nombres de 200 caracteres, también de a dos unidades UTF-16 (emoji) y de hangul,
	 * entran en sus columnas cortados con "…"; y el aviso lo escribe la organización del evento.
	 */
	@Test
	void un_titulo_y_un_nombre_de_200_caracteres_se_cortan_y_entran_en_sus_columnas() {
		TestOrganization escuela = organizations.create();
		for (String caracter : List.of("a", "한", "😀")) {
			// courses cuenta unidades UTF-16 y no caracteres: 200 de ellas son 100 emojis.
			String nombre = caracter.repeat(caracter.length() == 2 ? 100 : 200);
			Avisos.Curso curso = Avisos.curso(desafios, escuela, nombre);
			UUID desafio = desafioFalso(curso, caracter.repeat(200));

			publicar(escuela, evento(curso, desafio), false);

			Map<String, Object> aviso = jdbc.queryForMap("select title, body, char_length(title) as titulo, "
					+ "char_length(body) as cuerpo, organization_id from notifications_notification where recipient_id = ?",
					curso.ana().id());
			assertThat(((Number) aviso.get("titulo")).intValue()).isBetween(100, 120);
			assertThat((String) aviso.get("title")).startsWith("Nuevo desafío en ").endsWith("…").contains(caracter);
			// El cuerpo tiene más lugar: 200 + 200 y el texto fijo entran enteros, sin cortar.
			assertThat((String) aviso.get("body")).contains(nombre).contains(caracter.repeat(200)).endsWith(".");
			assertThat(((Number) aviso.get("cuerpo")).intValue()).isBetween(300, 500);
			assertThat(aviso.get("organization_id")).isEqualTo(escuela.id());
		}
	}

	/** Criterio 15. */
	@Test
	void un_titulo_con_html_se_guarda_como_texto_y_el_enlace_es_una_ruta_de_la_lista() {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra <b>2027</b>");
		String titulo = "<script>alert(1)</script><b>Matrices</b> & \"más\"";
		UUID desafio = desafioFalso(curso, titulo);

		publicar(escuela, evento(curso, desafio), false);

		Map<String, Object> aviso = avisos.de(curso.ana().id()).getFirst();
		assertThat((String) aviso.get("title")).isEqualTo("Nuevo desafío en Álgebra <b>2027</b>: " + titulo);
		assertThat((String) aviso.get("body")).contains(titulo).doesNotContain("&amp;", "&lt;");
		assertThat((String) aviso.get("link")).isEqualTo("/courses/" + curso.cohorte().id() + "/challenges/" + desafio)
				.doesNotContain("script", "http", "<");
	}

	/** Una cohorte que ya no existe o un desafío que ya no existe no inventan un texto. */
	@Test
	void si_el_desafio_ya_no_existe_no_hay_aviso_ni_falla() {
		TestOrganization escuela = organizations.create();
		Avisos.Curso curso = Avisos.curso(desafios, escuela, "Álgebra 2027");

		publicar(escuela, evento(curso, UUID.randomUUID()), false);

		assertThat(avisos.cuantos(curso.ana().id())).isZero();
	}

	/** Un desafío que no existe de verdad: el directorio de prueba lo devuelve con ese título. */
	private UUID desafioFalso(Avisos.Curso curso, String titulo) {
		UUID id = UUID.randomUUID();
		directorio.devolver(new ChallengeSummary(id, curso.cohorte().id(), ChallengeKind.THEORETICAL,
				ChallengeStatus.PUBLISHED, titulo, true, null));
		return id;
	}

	private static ChallengePublished evento(Avisos.Curso curso, UUID desafio) {
		return new ChallengePublished(curso.escuela().id(), curso.cohorte().id(), desafio, ChallengeKind.THEORETICAL,
				true, Instant.now());
	}

	/** Lo que haría quien causó el hecho: publica el evento en su transacción y en su organización. */
	private void publicar(TestOrganization escuela, Object evento, boolean deshacer) {
		TenantScope.run(escuela.id(), () -> transaction.executeWithoutResult(status -> {
			events.publishEvent(evento);
			if (deshacer) {
				status.setRollbackOnly();
			}
		}));
	}

	private static void esperar(CountDownLatch latch) {
		try {
			latch.await(10, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * El {@link ChallengeDirectory} de las pruebas de {@code notifications}: {@code @Primary}, da lo que el test le
	 * programó (un desafío que no existe en {@code challenges}, con el título que haga falta, o uno que falla) y lo
	 * demás lo pregunta al real. Va registrado en {@code PostgresTestConfiguration}, como los demás beans de prueba.
	 */
	public static final class Directorio implements ChallengeDirectory {

		private final ObjectProvider<ChallengeDirectory> todos;
		private final Map<UUID, ChallengeSummary> devueltos = new ConcurrentHashMap<>();
		private final Set<UUID> rotos = ConcurrentHashMap.newKeySet();

		public Directorio(ObjectProvider<ChallengeDirectory> todos) {
			this.todos = todos;
		}

		/** Desde acá, preguntar por ese desafío da este resumen. */
		void devolver(ChallengeSummary resumen) {
			devueltos.put(resumen.id(), resumen);
		}

		/** Desde acá, preguntar por ese desafío lanza. */
		void fallar(UUID challengeId) {
			rotos.add(challengeId);
		}

		@Override
		public Optional<ChallengeSummary> find(UUID challengeId) {
			if (rotos.contains(challengeId)) {
				throw new IllegalStateException("Un directorio de prueba que falla");
			}
			ChallengeSummary programado = devueltos.get(challengeId);
			if (programado != null) {
				return Optional.of(programado);
			}
			return todos.stream().filter(directorio -> directorio != this).findFirst().orElseThrow()
					.find(challengeId);
		}

		/** Los desafíos de una cohorte: este doble no programa nada acá, se lo pregunta al real. */
		@Override
		public List<ChallengeSummary> inCohort(UUID cohortId) {
			return todos.stream().filter(directorio -> directorio != this).findFirst().orElseThrow()
					.inCohort(cohortId);
		}
	}
}
