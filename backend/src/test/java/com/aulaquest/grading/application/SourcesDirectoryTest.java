package com.aulaquest.grading.application;

import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

import com.aulaquest.grading.spi.GradingSources;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El arranque se frena con dos {@code GradingSources} del mismo nombre o con un nombre que no sirve. */
class SourcesDirectoryTest {

	@Test
	void dos_con_el_mismo_requester_frenan_el_arranque() {
		assertThatThrownBy(() -> directorio(fuentes("practical"), fuentes("practical")))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("practical");
	}

	@Test
	void un_requester_que_no_son_minusculas_frena_el_arranque() {
		assertThatThrownBy(() -> directorio(fuentes("Practical"))).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> directorio(fuentes(""))).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void cada_uno_se_encuentra_por_su_nombre() {
		GradingSources practical = fuentes("practical");
		SourcesDirectory directorio = directorio(practical, fuentes("prueba"));

		assertThat(directorio.find("practical")).containsSame(practical);
		assertThat(directorio.find("otro")).isEmpty();
		assertThatThrownBy(() -> directorio.require("otro")).isInstanceOf(IllegalArgumentException.class);
		assertThat(new SourcesDirectory(new StaticListableBeanFactory().getBeanProvider(GradingSources.class))
				.find("practical")).isEmpty();
	}

	private static SourcesDirectory directorio(GradingSources... todas) {
		Map<String, Object> beans = new LinkedHashMap<>();
		for (int i = 0; i < todas.length; i++) {
			beans.put("fuentes" + i, todas[i]);
		}
		return new SourcesDirectory(new StaticListableBeanFactory(beans).getBeanProvider(GradingSources.class));
	}

	private static GradingSources fuentes(String requester) {
		return new GradingSources() {
			@Override
			public String requester() {
				return requester;
			}

			@Override
			public InputStream open(String ref) {
				return InputStream.nullInputStream();
			}
		};
	}
}
