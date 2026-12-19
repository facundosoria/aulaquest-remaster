package com.aulaquest.architecture.probes;

import java.sql.SQLException;
import java.util.List;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;
import jakarta.persistence.NamedNativeQuery;
import org.hibernate.Session;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Código que NO se puede escribir en un módulo: cada clase es una forma distinta de llegar a la base
 * con SQL nativo, que se saltea el filtro por organización. No se usan: existen para que
 * {@code DataOwnershipRulesTest} compruebe que las reglas las frenan.
 */
public final class NativeSqlProbes {

	private NativeSqlProbes() {
	}

	public static class ConEntityManager {
		Object run(EntityManager em) {
			return em.createNativeQuery("select 1").getSingleResult();
		}
	}

	public static class ConLaSesionDeHibernate {
		void run(Session session) {
			session.doWork(connection -> { });
		}
	}

	public static class ConProcedimientoAlmacenado {
		Object run(EntityManager em) {
			return em.createStoredProcedureQuery("algo");
		}
	}

	public static class ConJdbcTemplate {
		Object run(JdbcTemplate jdbc) {
			return jdbc.queryForList("select 1");
		}
	}

	public static class ConJdbcOperations {
		Object run(JdbcOperations jdbc) {
			return jdbc.queryForList("select 1");
		}
	}

	public static class ConJdbcClient {
		Object run(JdbcClient jdbc) {
			return jdbc.sql("select 1").query().listOfRows();
		}
	}

	public static class ConDataSource {
		void run(DataSource dataSource) throws SQLException {
			dataSource.getConnection().close();
		}
	}

	public interface ConQueryNativa {
		@Query(value = "select 1", nativeQuery = true)
		List<Object> run();
	}

	public interface ConNativeQuery {
		@NativeQuery("select 1")
		List<Object> run();
	}

	@NamedNativeQuery(name = "probe", query = "select 1")
	public static class ConConsultaNativaConNombre {
		void run() {
		}
	}
}
