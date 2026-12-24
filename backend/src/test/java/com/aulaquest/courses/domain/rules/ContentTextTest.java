package com.aulaquest.courses.domain.rules;

import java.util.List;

import com.aulaquest.platform.spi.error.ProblemException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContentTextTest {

	private static final List<String> BLANKS = List.of("\u115f", "\u1160", "\u3164", "\uffa0", "\u2800",
			Character.toString(0x1D159));

	@Test
	void un_texto_hecho_solo_de_lo_que_no_se_ve_es_como_vacio() {
		for (String blank : BLANKS) {
			for (String text : List.of(blank, blank + " " + blank, blank + "\u200d\u0301")) {
				assertThatThrownBy(() -> ContentText.title(text)).as("%04x", blank.codePointAt(0))
						.isInstanceOf(ProblemException.class);
				assertThat(ContentText.description(text)).isNull();
			}
		}
		assertThatThrownBy(() -> ContentText.title(String.join("", BLANKS))).isInstanceOf(ProblemException.class);
	}

	@Test
	void en_un_texto_que_se_ve_se_aceptan_tal_como_vinieron() {
		for (String text : List.of("a\u3164b", "\u1100\u1160\u11a8", "\u2801\u2800\u2803", "👩\u200d🏫", "한국어")) {
			assertThat(ContentText.title(text)).isEqualTo(text);
			assertThat(ContentText.description(text)).isEqualTo(text);
		}
	}
}
