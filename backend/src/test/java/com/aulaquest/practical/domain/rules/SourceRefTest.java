package com.aulaquest.practical.domain.rules;

import java.util.UUID;

import com.aulaquest.practical.domain.rules.SourceRef.RequestKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Las referencias y la clave que van y vuelven de {@code grading}: forma fija (criterio 24). */
class SourceRefTest {

	private static final UUID ID = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

	@Test
	void la_referencia_del_codigo_y_la_de_las_pruebas_van_y_vuelven() {
		assertThat(SourceRef.source(ID).format()).isEqualTo("src:0f8fad5b-d9cb-469f-a165-70867728950e");
		assertThat(SourceRef.tests(ID).format()).isEqualTo("tests:0f8fad5b-d9cb-469f-a165-70867728950e");
		assertThat(SourceRef.parse("src:" + ID)).contains(new SourceRef(SourceRef.Kind.SOURCE, ID));
		assertThat(SourceRef.parse("tests:" + ID)).contains(new SourceRef(SourceRef.Kind.TESTS, ID));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {
			"",
			"src:",
			"0f8fad5b-d9cb-469f-a165-70867728950e",
			"SRC:0f8fad5b-d9cb-469f-a165-70867728950e",
			"src:0F8FAD5B-D9CB-469F-A165-70867728950E",
			"src:0f8fad5bd9cb469fa16570867728950e",
			"src:1-1-1-1-1",
			"src:0f8fad5b-d9cb-469f-a165-70867728950e ",
			" src:0f8fad5b-d9cb-469f-a165-70867728950e",
			"src:0f8fad5b-d9cb-469f-a165-70867728950e/../x",
			"src:0f8fad5b-d9cb-469f-a165-70867728950g",
			"src:0f8fad5b+d9cb-469f-a165-70867728950e",
			"test:0f8fad5b-d9cb-469f-a165-70867728950e",
			"tests:src:0f8fad5b-d9cb-469f-a165-70867728950e",
			"att:0f8fad5b-d9cb-469f-a165-70867728950e:s1:j1",
	})
	void lo_que_no_tiene_la_forma_no_es_una_referencia(String ref) {
		assertThat(SourceRef.parse(ref)).isEmpty();
	}

	@Test
	void la_clave_del_pedido_va_y_vuelve_y_mide_46() {
		RequestKey clave = new RequestKey(ID, 2, 3);

		assertThat(clave.format()).isEqualTo("att:0f8fad5b-d9cb-469f-a165-70867728950e:s2:j3").hasSize(46);
		assertThat(RequestKey.parse(clave.format())).contains(clave);
	}

	@Test
	void el_trabajo_que_sigue_es_de_la_misma_entrega_y_no_hay_cuarto() {
		RequestKey primero = new RequestKey(ID, 1, 1);

		assertThat(primero.nextJob()).isEqualTo(new RequestKey(ID, 1, 2));
		assertThat(primero.isLastJob()).isFalse();
		assertThat(primero.nextJob().nextJob().isLastJob()).isTrue();
		assertThatThrownBy(() -> primero.nextJob().nextJob().nextJob()).isInstanceOf(IllegalStateException.class);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {
			"",
			"att:0f8fad5b-d9cb-469f-a165-70867728950e",
			"att:0f8fad5b-d9cb-469f-a165-70867728950e:s0:j1",
			"att:0f8fad5b-d9cb-469f-a165-70867728950e:s6:j1",
			"att:0f8fad5b-d9cb-469f-a165-70867728950e:s1:j0",
			"att:0f8fad5b-d9cb-469f-a165-70867728950e:s1:j4",
			"att:0f8fad5b-d9cb-469f-a165-70867728950e:s01:j1",
			"att:0f8fad5b-d9cb-469f-a165-70867728950e:s1:j1x",
			"att:0f8fad5b-d9cb-469f-a165-70867728950e:j1:s1",
			"att:0f8fad5b-d9cb-469f-a165-70867728950e:s١:j1",
			"att:0F8FAD5B-D9CB-469F-A165-70867728950E:s1:j1",
			"ATT:0f8fad5b-d9cb-469f-a165-70867728950e:s1:j1",
			"src:0f8fad5b-d9cb-469f-a165-70867728950e",
	})
	void lo_que_no_tiene_la_forma_no_es_una_clave(String clave) {
		assertThat(RequestKey.parse(clave)).isEmpty();
	}

	@Test
	void una_clave_fuera_de_rango_no_se_arma() {
		assertThatThrownBy(() -> new RequestKey(ID, 6, 1)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RequestKey(ID, 1, 4)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new RequestKey(null, 1, 1)).isInstanceOf(IllegalArgumentException.class);
	}

	/** Las de la prueba de la solución (grading-confianza): la clave de una entrega y la de una prueba no se confunden. */
	@Test
	void las_referencias_y_la_clave_de_la_solucion_van_y_vuelven() {
		assertThat(SourceRef.referenceSource(ID).format()).isEqualTo("refsrc:" + ID);
		assertThat(SourceRef.referenceTests(ID).format()).isEqualTo("reftests:" + ID);
		assertThat(SourceRef.parse("refsrc:" + ID)).contains(new SourceRef(SourceRef.Kind.REFERENCE_SOURCE, ID));
		assertThat(SourceRef.parse("reftests:" + ID)).contains(new SourceRef(SourceRef.Kind.REFERENCE_TESTS, ID));
		SourceRef.ReferenceKey clave = new SourceRef.ReferenceKey(ID, 3, 2);
		assertThat(clave.format()).isEqualTo("ref:" + ID + ":r3:j2");
		assertThat(SourceRef.ReferenceKey.parse(clave.format())).contains(clave);
		assertThat(RequestKey.parse(clave.format())).isEmpty();
		assertThat(SourceRef.ReferenceKey.parse(new RequestKey(ID, 1, 1).format())).isEmpty();
		assertThat(SourceRef.parse(clave.format())).isEmpty();
		for (String mala : new String[] {null, "ref:" + ID, "ref:" + ID + ":r0:j1", "ref:" + ID + ":r4:j1",
				"ref:" + ID + ":r1:j0", "ref:" + ID + ":r1:j4", "ref:" + ID + ":s1:j1", "ref:" + ID + ":r1:j1x"}) {
			assertThat(SourceRef.ReferenceKey.parse(mala)).as(mala).isEmpty();
		}
		assertThatThrownBy(() -> new SourceRef.ReferenceKey(ID, 4, 1)).isInstanceOf(IllegalArgumentException.class);
	}
}
