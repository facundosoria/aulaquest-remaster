package com.aulaquest.platform.infrastructure.security;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;

import static org.assertj.core.api.Assertions.assertThat;

class BodyLimitFilterTest {

	private static final int LIMIT = 100;

	private final AtomicReference<Exception> rejected = new AtomicReference<>();
	private final AtomicInteger read = new AtomicInteger(-1);
	private final BodyLimitFilter filter = new BodyLimitFilter(DataSize.ofBytes(LIMIT),
			(request, response, handler, exception) -> {
				rejected.set(exception);
				return null;
			});

	/** @param declared el {@code Content-Length} que se informa; -1 si no viene */
	private void send(String method, String path, int size, long declared) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest(method, path) {
			@Override
			public long getContentLengthLong() {
				return declared;
			}
		};
		request.setContent(new byte[size]);
		try {
			filter.doFilter(request, new MockHttpServletResponse(),
					(limited, response) -> read.set(limited.getInputStream().readAllBytes().length));
		} catch (ProblemException cut) {
			// Cortado mientras se leía: en la aplicación lo resuelve el manejador de errores.
			rejected.set(cut);
		}
	}

	private void assertRejected() {
		assertThat(rejected.get()).isInstanceOfSatisfying(ProblemException.class,
				problem -> assertThat(problem.type()).isEqualTo(ProblemType.PAYLOAD_TOO_LARGE));
		assertThat(read).hasValue(-1);
	}

	@Test
	void justo_en_el_tope_pasa_con_y_sin_content_length() throws Exception {
		send("POST", "/api/v1/x", LIMIT, LIMIT);
		assertThat(read).hasValue(LIMIT);

		read.set(-1);
		send("POST", "/api/v1/x", LIMIT, -1);
		assertThat(read).hasValue(LIMIT);
		assertThat(rejected.get()).isNull();
	}

	@Test
	void un_content_length_de_mas_se_rechaza_sin_leer() throws Exception {
		send("POST", "/api/v1/x", 0, LIMIT + 1);

		assertRejected();
	}

	@Test
	void sin_content_length_se_corta_al_pasar_el_tope() throws Exception {
		send("POST", "/api/v1/x", LIMIT + 1, -1);

		assertRejected();
	}

	@Test
	void un_content_length_falso_no_alcanza_para_pasar() throws Exception {
		send("POST", "/api/v1/x", LIMIT + 1, 10);

		assertRejected();
	}

	@Test
	void solo_guardar_archivos_de_un_practico_tiene_un_tope_mayor() throws Exception {
		String workspace = "/api/v1/practical/attempts/1/workspace";
		int fiveMegas = 5 * 1024 * 1024;

		send("PUT", workspace, fiveMegas, fiveMegas);
		assertThat(read).hasValue(fiveMegas);

		read.set(-1);
		send("PUT", workspace, 0, fiveMegas + 1);
		assertRejected();

		rejected.set(null);
		send("POST", workspace, LIMIT + 1, -1);
		assertRejected();
	}
}
