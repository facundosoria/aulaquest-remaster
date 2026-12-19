package com.aulaquest.economy.domain.rules;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GrantConceptsTest {

	@Test
	void un_concepto_de_la_lista_deja_su_texto_en_el_libro() {
		assertThat(GrantConcepts.description(GrantConcept.CLASS_PARTICIPATION, GrantOperation.CREDIT, null))
				.isEqualTo("Participación en clase");
		assertThat(GrantConcepts.description(GrantConcept.LATE_SUBMISSION, GrantOperation.DEBIT, null))
				.isEqualTo("Entrega fuera de término");
	}

	@Test
	void un_concepto_que_no_vale_para_la_operacion_no_pasa() {
		assertThatThrownBy(() -> GrantConcepts.description(GrantConcept.CLASS_PARTICIPATION, GrantOperation.DEBIT, null))
				.isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> GrantConcepts.description(GrantConcept.RULES_BREACH, GrantOperation.CREDIT, null))
				.isInstanceOf(ProblemException.class);
	}

	@Test
	void otro_vale_para_las_dos_y_deja_el_motivo_sin_espacios_en_las_puntas() {
		assertThat(GrantConcepts.description(GrantConcept.OTHER, GrantOperation.CREDIT, "  Ayudó en el laboratorio "))
				.isEqualTo("Ayudó en el laboratorio");
		assertThat(GrantConcepts.description(GrantConcept.OTHER, GrantOperation.DEBIT, "Rompió algo")).isEqualTo("Rompió algo");
	}

	@Test
	void el_motivo_va_solo_con_otro_y_con_otro_es_obligatorio() {
		assertThatThrownBy(() -> GrantConcepts.description(GrantConcept.CLASS_WORK, GrantOperation.CREDIT, "texto"))
				.isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> GrantConcepts.description(GrantConcept.OTHER, GrantOperation.CREDIT, null))
				.isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> GrantConcepts.description(GrantConcept.OTHER, GrantOperation.CREDIT, "   "))
				.isInstanceOf(ProblemException.class);
	}

	@Test
	void el_motivo_tiene_hasta_cien_caracteres_tambien_en_hangul() {
		assertThat(GrantConcepts.description(GrantConcept.OTHER, GrantOperation.CREDIT, "a".repeat(100))).hasSize(100);
		assertThat(GrantConcepts.description(GrantConcept.OTHER, GrantOperation.CREDIT, "한".repeat(100))).hasSize(100);
		assertThatThrownBy(() -> GrantConcepts.description(GrantConcept.OTHER, GrantOperation.CREDIT, "a".repeat(101)))
				.isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> GrantConcepts.description(GrantConcept.OTHER, GrantOperation.CREDIT, "한".repeat(101)))
				.isInstanceOf(ProblemException.class);
		// Fuera del plano básico cada letra ocupa dos char de Java; PostgreSQL cuenta letras, igual que la regla.
		String clave = "𝄞";
		assertThat(GrantConcepts.description(GrantConcept.OTHER, GrantOperation.CREDIT, clave.repeat(100))).hasSize(200);
		assertThatThrownBy(() -> GrantConcepts.description(GrantConcept.OTHER, GrantOperation.CREDIT, clave.repeat(101)))
				.isInstanceOf(ProblemException.class);
	}

	@Test
	void sin_concepto_o_sin_operacion_no_pasa() {
		assertThatThrownBy(() -> GrantConcepts.description(null, GrantOperation.CREDIT, null))
				.isInstanceOf(ProblemException.class);
		assertThatThrownBy(() -> GrantConcepts.description(GrantConcept.OTHER, null, "x"))
				.isInstanceOf(ProblemException.class);
	}

	@Test
	void un_texto_optativo_vacio_es_nulo_y_tambien_tiene_tope() {
		assertThat(GrantConcepts.optional("  ", "El motivo")).isNull();
		assertThat(GrantConcepts.optional(" ok ", "El motivo")).isEqualTo("ok");
		assertThatThrownBy(() -> GrantConcepts.optional("x".repeat(101), "El motivo")).isInstanceOf(ProblemException.class);
	}
}
