package com.aulaquest.practical.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import com.aulaquest.grading.spi.GradingProfile;
import org.junit.jupiter.api.Test;

class ContentVersionTest {

	private static final PlanSuite SUITE = new PlanSuite("a", List.of("ATest"), 30, 100);

	@Test
	void cambiar_cualquier_parte_del_contenido_cambia_el_hash() {
		GradingProfile java = GradingProfile.JAVA21_JUNIT;
		String base = ContentVersion.planHash("docente", "plantilla", java, 60, 512, List.of(SUITE));

		assertThat(ContentVersion.planHash("docente", "plantilla", java, 60, 512, List.of(SUITE))).isEqualTo(base)
				.hasSize(64);
		assertThat(Stream.of(
				ContentVersion.planHash("otro", "plantilla", java, 60, 512, List.of(SUITE)),
				ContentVersion.planHash("docente", "otra", java, 60, 512, List.of(SUITE)),
				ContentVersion.planHash("docentep", "lantilla", java, 60, 512, List.of(SUITE)),
				ContentVersion.planHash("docente", "plantilla", GradingProfile.NODE22_VITEST, 60, 512, List.of(SUITE)),
				ContentVersion.planHash("docente", "plantilla", java, 61, 512, List.of(SUITE)),
				ContentVersion.planHash("docente", "plantilla", java, null, 512, List.of(SUITE)),
				ContentVersion.planHash("docente", "plantilla", java, 60, 513, List.of(SUITE)),
				ContentVersion.planHash("docente", "plantilla", java, 60, 512,
						List.of(new PlanSuite("a", List.of("ATest"), 30, 99))),
				ContentVersion.planHash("docente", "plantilla", java, 60, 512,
						List.of(new PlanSuite("a", List.of("BTest"), 30, 100)))))
				.doesNotContain(base).doesNotHaveDuplicates();
	}
}
