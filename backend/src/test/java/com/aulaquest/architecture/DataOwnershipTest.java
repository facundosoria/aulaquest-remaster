package com.aulaquest.architecture;

import com.aulaquest.platform.spi.tenant.GlobalEntity;
import com.aulaquest.testsupport.SourceTree;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.properties.HasName;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import jakarta.persistence.NamedNativeQueries;
import jakarta.persistence.NamedNativeQuery;
import jakarta.persistence.NamedStoredProcedureQuery;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.springframework.data.jpa.repository.Query;

import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.nameStartingWith;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noCodeUnits;

/**
 * De quién es cada dato: de una organización, y de un módulo. Son las reglas que hacen que el
 * aislamiento entre organizaciones no dependa de acordarse de filtrar.
 */
@AnalyzeClasses(packages = SourceTree.ROOT_PACKAGE, importOptions = ImportOption.DoNotIncludeTests.class)
class DataOwnershipTest {

	private static final String ROOT = SourceTree.ROOT_PACKAGE;
	private static final String SIN_FILTRO = "el SQL nativo no pasa por el filtro de organización";

	@ArchTest
	static final ArchRule toda_entity_es_de_una_organizacion_o_se_declara_global =
			classes().that().areAnnotatedWith(Entity.class)
					.should(declararDeQuienEs())
					.because("una entity con @TenantId se filtra y se guarda sola por organización; la que no "
							+ "es de ninguna lo dice con @GlobalEntity y su motivo")
					.allowEmptyShould(true);

	@ArchTest
	static final ArchRule la_tabla_de_una_entity_lleva_el_prefijo_de_su_modulo =
			classes().that().areAnnotatedWith(Entity.class)
					.should(usarUnaTablaDeSuModulo())
					.because("cada tabla tiene un módulo dueño")
					.allowEmptyShould(true);

	// Las cuatro reglas que siguen cierran la única salida del filtro por organización: el SQL nativo.
	// DataOwnershipRulesTest comprueba que cada forma conocida de escribirlo rompe alguna.

	@ArchTest
	static final ArchRule sin_sql_nativo_por_jpa =
			noClasses().that().resideInAPackage(ROOT + "..")
					.should().callMethodWhere(target(nombreDeSqlNativo())
							.and(target(owner(resideInAnyPackage("jakarta.persistence..", "org.hibernate..")))))
					.because(SIN_FILTRO);

	@ArchTest
	static final ArchRule sin_sql_nativo_por_jdbc =
			noClasses().that().resideInAPackage(ROOT + "..")
					.should().dependOnClassesThat()
					.resideInAnyPackage("java.sql..", "javax.sql..", "org.springframework.jdbc..")
					.because(SIN_FILTRO);

	@ArchTest
	static final ArchRule sin_sql_nativo_en_repositorios =
			methods().that().areAnnotatedWith(Query.class)
					.should(noSerNativa())
					.because(SIN_FILTRO)
					.allowEmptyShould(true);

	@ArchTest
	static final ArchRule sin_sql_nativo_anotado =
			noCodeUnits().should().beAnnotatedWith("org.springframework.data.jpa.repository.NativeQuery")
					.orShould().beDeclaredInClassesThat().areAnnotatedWith(NamedNativeQuery.class)
					.orShould().beDeclaredInClassesThat().areAnnotatedWith(NamedNativeQueries.class)
					.orShould().beDeclaredInClassesThat().areAnnotatedWith(NamedStoredProcedureQuery.class)
					.because(SIN_FILTRO)
					.allowEmptyShould(true);

	private static DescribedPredicate<HasName> nombreDeSqlNativo() {
		return nameStartingWith("createNativeQuery").or(nameStartingWith("createNativeMutationQuery"))
				.or(nameStartingWith("createStoredProcedure")).or(nameStartingWith("doWork"))
				.or(nameStartingWith("doReturningWork"));
	}

	private static ArchCondition<JavaClass> declararDeQuienEs() {
		return new ArchCondition<>("tener un campo @TenantId o estar anotada con @GlobalEntity, y no las dos cosas") {
			@Override
			public void check(JavaClass entity, ConditionEvents events) {
				boolean deUnaOrganizacion = entity.getAllFields().stream()
						.anyMatch(field -> field.isAnnotatedWith(TenantId.class));
				boolean global = entity.isAnnotatedWith(GlobalEntity.class);
				if (deUnaOrganizacion == global) {
					events.add(SimpleConditionEvent.violated(entity, entity.getName()
							+ (global ? " tiene @TenantId y @GlobalEntity a la vez" : " no dice de quién es: le falta "
							+ "un campo @TenantId o la anotación @GlobalEntity")));
				}
			}
		};
	}

	private static ArchCondition<JavaClass> usarUnaTablaDeSuModulo() {
		return new ArchCondition<>("declarar @Table con un nombre que empiece con el de su módulo") {
			@Override
			public void check(JavaClass entity, ConditionEvents events) {
				String module = entity.getPackageName().substring(ROOT.length() + 1).split("\\.")[0];
				String table = entity.tryGetAnnotationOfType(Table.class).map(Table::name).orElse("");
				if (!table.startsWith(module + "_")) {
					events.add(SimpleConditionEvent.violated(entity, String.format(
							"%s usa la tabla '%s': tiene que llamarse %s_<algo>", entity.getName(), table, module)));
				}
			}
		};
	}

	private static ArchCondition<JavaMethod> noSerNativa() {
		return new ArchCondition<>("no usar nativeQuery") {
			@Override
			public void check(JavaMethod method, ConditionEvents events) {
				if (method.getAnnotationOfType(Query.class).nativeQuery()) {
					events.add(SimpleConditionEvent.violated(method, method.getFullName() + " usa SQL nativo"));
				}
			}
		};
	}
}
