package com.aulaquest.platform.api.error;

import java.util.Map;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sin contexto de Spring: el manejador y un controller de sonda montados a mano. */
class GlobalExceptionHandlerTest {

	private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Probe())
			.setControllerAdvice(new GlobalExceptionHandler())
			.build();

	@Test
	void una_ProblemException_sale_con_el_tipo_y_el_status_del_catalogo() throws Exception {
		mvc.perform(get("/probe/sin-saldo"))
				.andExpect(status().isConflict())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.type").value("urn:aulaquest:problem:conflict"))
				.andExpect(jsonPath("$.title").value("Conflicto"))
				.andExpect(jsonPath("$.detail").value("No alcanzan las monedas."))
				.andExpect(jsonPath("$.faltan").value(3));
	}

	@Test
	void un_cuerpo_invalido_devuelve_los_campos_rechazados() throws Exception {
		mvc.perform(post("/probe/alta").contentType(MediaType.APPLICATION_JSON).content("{\"nombre\":\"\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.type").value("urn:aulaquest:problem:validation-error"))
				.andExpect(jsonPath("$.errors.nombre").value("El nombre es obligatorio"));
	}

	@Test
	void un_json_roto_es_error_del_cliente() throws Exception {
		mvc.perform(post("/probe/alta").contentType(MediaType.APPLICATION_JSON).content("{"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.type").value("urn:aulaquest:problem:validation-error"));
	}

	/** Los cuerpos con los que Jackson copia en su mensaje lo que llegó: un texto suelto, un valor sin comillas, lo que sobra. */
	@ParameterizedTest
	@ValueSource(strings = { "\"MARCA frase clave\"", "{\"nombre\":MARCA123}", "{\"nombre\":\"a\"} MARCA", "MARCA" })
	void un_cuerpo_ilegible_no_deja_en_el_log_lo_que_traia(String cuerpo) throws Exception {
		// Sobre el logger y no sobre la consola: la consola es de todos los tests que corren en paralelo.
		Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
		ListAppender<ILoggingEvent> log = new ListAppender<>();
		log.start();
		logger.addAppender(log);
		try {
			mvc.perform(post("/probe/alta").contentType(MediaType.APPLICATION_JSON).content(cuerpo))
					.andExpect(status().isBadRequest())
					.andExpect(content().string(not(containsString("MARCA"))));
		} finally {
			logger.detachAppender(log);
		}

		assertThat(log.list).anySatisfy(line -> assertThat(line.getFormattedMessage()).startsWith("Cuerpo ilegible"))
				.allSatisfy(line -> {
					assertThat(line.getFormattedMessage()).doesNotContain("MARCA");
					assertThat(line.getThrowableProxy()).isNull();
				});
	}

	@Test
	void lo_que_spring_ya_clasifico_conserva_su_status() throws Exception {
		mvc.perform(delete("/probe/sin-saldo"))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.type").value("urn:aulaquest:problem:method-not-allowed"));
	}

	@Test
	void un_bug_sale_como_500_sin_detalle_interno() throws Exception {
		mvc.perform(get("/probe/bug"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.type").value("urn:aulaquest:problem:internal-error"))
				.andExpect(content().string(not(containsString("tabla_secreta"))));
	}

	/** Anidado en la clase de test: así Spring Boot lo deja fuera del escaneo de componentes. */
	@RestController
	static class Probe {

		@GetMapping("/probe/sin-saldo")
		String sinSaldo() {
			throw new ProblemException(ProblemType.CONFLICT, "No alcanzan las monedas.", Map.of("faltan", 3));
		}

		@PostMapping("/probe/alta")
		String alta(@Valid @RequestBody Alta alta) {
			return alta.nombre();
		}

		@GetMapping("/probe/bug")
		String bug() {
			throw new IllegalStateException("falla al leer tabla_secreta");
		}
	}

	record Alta(@NotBlank(message = "El nombre es obligatorio") String nombre) {
	}
}
