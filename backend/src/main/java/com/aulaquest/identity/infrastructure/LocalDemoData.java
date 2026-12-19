package com.aulaquest.identity.infrastructure;

import java.util.Map;

import com.aulaquest.identity.application.AccountService;
import com.aulaquest.identity.application.OrganizationService;
import com.aulaquest.identity.application.OrganizationView;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Con el perfil {@code local}, deja una organización y un usuario por rol para poder entrar apenas
 * arranca la aplicación. Son datos inventados y la clave está a la vista: fuera de ese perfil esta
 * clase no existe.
 */
@Component
@Profile("local")
class LocalDemoData implements ApplicationRunner {

	static final String ORGANIZATION = "demo";
	static final String PASSWORD = "aulaquest-demo";

	/** Rol y cómo se llama en la escuela: de ahí salen el email y el apellido. */
	private static final Map<Role, String> USERS = Map.of(
			Role.ADMIN, "admin",
			Role.GESTOR, "gestor",
			Role.PROFESSOR, "docente",
			Role.STUDENT, "alumno");

	private static final Logger log = LoggerFactory.getLogger(LocalDemoData.class);

	private final OrganizationService organizations;
	private final AccountService accounts;

	LocalDemoData(OrganizationService organizations, AccountService accounts) {
		this.organizations = organizations;
		this.accounts = accounts;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (organizations.find(ORGANIZATION).isPresent()) {
			return;
		}
		OrganizationView demo = organizations.create(ORGANIZATION, "Escuela Demo");
		TenantScope.run(demo.id(), () -> USERS.forEach((role, name) ->
				accounts.provision(name + "@demo.test", "Usuario", "de prueba " + name, PASSWORD, role, false)));
		log.info("Datos locales creados: organización '{}', usuarios {} (@demo.test) con la clave '{}'.",
				ORGANIZATION, USERS.values(), PASSWORD);
	}
}
