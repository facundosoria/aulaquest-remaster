package com.aulaquest.identity;

import java.util.List;
import java.util.UUID;

import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.AccountSummary;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganization;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@link AccountDirectory}: lo que otro módulo ve de las cuentas, siempre dentro de una organización. */
@IntegrationTest
class DirectorioDeCuentasIT {

	private final TestOrganizations organizations;
	private final AccountDirectory directory;

	@Autowired
	DirectorioDeCuentasIT(TestOrganizations organizations, AccountDirectory directory) {
		this.organizations = organizations;
		this.directory = directory;
	}

	@Test
	void cada_organizacion_ve_solo_sus_cuentas() {
		TestOrganization a = organizations.create();
		TestOrganization b = organizations.create();
		UUID docenteDeA = a.user(Role.PROFESSOR).id();
		UUID docenteDeB = b.user(Role.PROFESSOR).id();

		assertThat(TenantScope.call(a.id(), () -> directory.find(docenteDeA))).hasValueSatisfying(account -> {
			assertThat(account.id()).isEqualTo(docenteDeA);
			assertThat(account.email()).isEqualTo("professor@aulaquest.test");
			assertThat(account.firstNames()).isEqualTo("Usuario");
			assertThat(account.lastNames()).isEqualTo("PROFESSOR");
			assertThat(account.role()).isEqualTo("PROFESSOR");
			assertThat(account.status()).isEqualTo("ACTIVE");
			assertThat(account.isActive()).isTrue();
			assertThat(account.isStudent()).isFalse();
		});
		assertThat(TenantScope.call(a.id(), () -> directory.find(docenteDeB))).isEmpty();
		assertThat(TenantScope.call(b.id(), () -> directory.find(docenteDeA))).isEmpty();
		assertThat(TenantScope.call(a.id(), () -> directory.find(UUID.randomUUID()))).isEmpty();

		List<AccountSummary> found = TenantScope.call(a.id(), () -> directory.findAll(List.of(
				docenteDeA, a.user(Role.STUDENT).id(), docenteDeB, b.user(Role.ADMIN).id(), UUID.randomUUID())));
		assertThat(found).extracting(AccountSummary::id)
				.containsExactlyInAnyOrder(docenteDeA, a.user(Role.STUDENT).id());
		assertThat(found).filteredOn(AccountSummary::isStudent).extracting(AccountSummary::role).containsExactly("STUDENT");
		assertThat(TenantScope.call(a.id(), () -> directory.findAll(List.of()))).isEmpty();
	}

	@Test
	void sin_organizacion_en_el_hilo_no_busca() {
		UUID cualquiera = organizations.create().user(Role.ADMIN).id();

		assertThatThrownBy(() -> directory.find(cualquiera)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> directory.findAll(List.of(cualquiera))).isInstanceOf(IllegalStateException.class);
	}
}
