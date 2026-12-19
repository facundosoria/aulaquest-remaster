package com.aulaquest.identity.application;

import java.time.Clock;
import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.PasswordPolicy;
import com.aulaquest.identity.domain.Role;
import com.aulaquest.identity.domain.port.Accounts;
import com.aulaquest.identity.domain.port.PasswordHasher;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.Pages;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las cuentas de la organización del pedido. Ningún método recibe la organización: es la del hilo
 * ({@code TenantScope}), y lo que es de otra no se ve.
 */
@Service
public class AccountService {

	private static final Sort BY_NAME = Sort.by("lastNames", "firstNames", "id");

	private final Accounts accounts;
	private final PasswordHasher passwordHasher;
	private final Clock clock;

	public AccountService(Accounts accounts, PasswordHasher passwordHasher, Clock clock) {
		this.accounts = accounts;
		this.passwordHasher = passwordHasher;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Page<AccountView> list(int page, int size) {
		return accounts.findAll(Pages.request(page, size, BY_NAME)).map(AccountView::of);
	}

	@Transactional(readOnly = true)
	public AccountView get(UUID id) {
		return accounts.findById(id).map(AccountView::of)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe esa cuenta."));
	}

	/**
	 * El alta directa solo crea administradores: nacen activos y obligados a cambiar la clave que
	 * les eligió otro. Los demás roles entran por invitación.
	 */
	@Transactional
	public AccountView createAdministrator(String email, String firstNames, String lastNames, String password) {
		return provision(email, firstNames, lastNames, password, Role.ADMIN, true);
	}

	/**
	 * Crea una cuenta activa de cualquier rol, sin invitación ni correo. Es para los datos de
	 * arranque del perfil local y de los tests: ningún endpoint llega acá con un rol elegido.
	 */
	@Transactional
	public AccountView provision(String email, String firstNames, String lastNames, String password, Role role,
			boolean mustChangePassword) {
		PasswordPolicy.problemWith(password).ifPresent(problem -> {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, problem);
		});
		String normalizedEmail = Account.normalizeEmail(email);
		if (accounts.existsByEmailAndDeactivatedAtIsNull(normalizedEmail)) {
			throw new ProblemException(ProblemType.CONFLICT, "Ya existe una cuenta con ese email.");
		}
		Account account = new Account(normalizedEmail, firstNames, lastNames, role, AccountStatus.ACTIVE,
				passwordHasher.hash(password), mustChangePassword, clock.instant());
		return AccountView.of(accounts.save(account));
	}
}
