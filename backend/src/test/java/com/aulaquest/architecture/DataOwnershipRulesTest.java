package com.aulaquest.architecture;

import java.util.List;

import com.aulaquest.architecture.probes.NativeSqlProbes;
import com.aulaquest.testsupport.SourceTree;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prueba de las reglas, no del código: una regla que prohíbe algo vale lo que las formas de
 * romperla que ve. Cada forma conocida de escribir SQL nativo tiene que romper alguna regla; si
 * aparece una nueva, se suma primero a {@link NativeSqlProbes} y tiene que fallar acá.
 */
class DataOwnershipRulesTest {

	private static final List<ArchRule> SIN_SQL_NATIVO = List.of(
			DataOwnershipTest.sin_sql_nativo_por_jpa,
			DataOwnershipTest.sin_sql_nativo_por_jdbc,
			DataOwnershipTest.sin_sql_nativo_en_repositorios,
			DataOwnershipTest.sin_sql_nativo_anotado);

	@ParameterizedTest
	@ValueSource(classes = {
			NativeSqlProbes.ConEntityManager.class,
			NativeSqlProbes.ConLaSesionDeHibernate.class,
			NativeSqlProbes.ConProcedimientoAlmacenado.class,
			NativeSqlProbes.ConJdbcTemplate.class,
			NativeSqlProbes.ConJdbcOperations.class,
			NativeSqlProbes.ConJdbcClient.class,
			NativeSqlProbes.ConDataSource.class,
			NativeSqlProbes.ConQueryNativa.class,
			NativeSqlProbes.ConNativeQuery.class,
			NativeSqlProbes.ConConsultaNativaConNombre.class,
	})
	void cada_forma_de_sql_nativo_rompe_alguna_regla(Class<?> probe) {
		JavaClasses classes = new ClassFileImporter().importClasses(probe);

		assertThat(SIN_SQL_NATIVO).anyMatch(rule -> rule.evaluate(classes).hasViolation());
	}

	/** Sin esto el test de arriba pasaría también con una regla que lo rechaza todo. */
	@Test
	void el_codigo_que_no_usa_sql_nativo_no_rompe_ninguna() {
		JavaClasses classes = new ClassFileImporter().importClasses(SourceTree.class);

		assertThat(SIN_SQL_NATIVO).noneMatch(rule -> rule.evaluate(classes).hasViolation());
	}
}
