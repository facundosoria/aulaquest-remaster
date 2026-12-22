package com.aulaquest.identity.infrastructure;

import java.util.List;
import java.util.stream.Stream;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.application.OrganizationService;
import com.aulaquest.identity.application.OrganizationView;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Con el perfil {@code local}, deja dos organizaciones con usuarios de cada rol para poder entrar
 * apenas arranca la aplicación y para probar que una organización no ve lo de la otra. Son datos
 * inventados y la clave está a la vista: fuera de ese perfil esta clase no existe.
 *
 * <p>Se puede arrancar sobre una base que ya tenía parte: crea solo lo que falta y no toca lo que
 * existe.
 */
@Component
@Profile("local")
class LocalDemoData implements ApplicationRunner {

	static final String PASSWORD = "aulaquest-demo";

	/** Cómo se llama el usuario en la escuela: de ahí salen el email y el apellido. */
	private record User(String name, Role role) {
	}

	private record School(String slug, String name, List<User> users) {
	}

	private static final List<User> ONE_PER_ROLE = List.of(
			new User("admin", Role.ADMIN),
			new User("gestor", Role.GESTOR),
			new User("docente", Role.PROFESSOR),
			new User("alumno", Role.STUDENT));

	private static final List<School> SCHOOLS = List.of(
			new School("demo", "Escuela Demo", Stream.concat(ONE_PER_ROLE.stream(),
					Stream.of(new User("docente2", Role.PROFESSOR), new User("alumno2", Role.STUDENT))).toList()),
			new School("demo2", "Escuela Demo 2", ONE_PER_ROLE));

	private static final Logger log = LoggerFactory.getLogger(LocalDemoData.class);

	private final OrganizationService organizations;
	private final AccountService accounts;

	LocalDemoData(OrganizationService organizations, AccountService accounts) {
		this.organizations = organizations;
		this.accounts = accounts;
	}

	@Override
	public void run(ApplicationArguments args) {
		SCHOOLS.forEach(this::complete);
	}

	private void complete(School school) {
		OrganizationView organization = organizations.find(school.slug())
				.orElseGet(() -> organizations.create(school.slug(), school.name()));
		TenantScope.run(organization.id(), () -> school.users().forEach(user -> provision(school, user)));
	}

	private void provision(School school, User user) {
		String email = user.name() + "@" + school.slug() + ".test";
		try {
			accounts.provision(email, "Usuario", "de prueba " + user.name(), PASSWORD, user.role(), false);
			log.info("Datos locales: cuenta '{}' creada en '{}' con la clave '{}'.", email, school.slug(), PASSWORD);
		} catch (ProblemException problem) {
			if (problem.type() != ProblemType.CONFLICT) {
				throw problem;
			}
		}
	}
}
