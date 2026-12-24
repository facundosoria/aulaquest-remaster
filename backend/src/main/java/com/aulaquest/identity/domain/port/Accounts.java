package com.aulaquest.identity.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Las cuentas de la organización del hilo: ninguna consulta de acá ve las de otra. */
public interface Accounts {

	Account save(Account account);

	/** Guarda ya: la violación del índice del email se ve acá y no al confirmar. */
	Account saveAndFlush(Account account);

	Optional<Account> findById(UUID id);

	/** Las que existen entre esos ids; las de otra organización no aparecen. */
	List<Account> findByIdIn(Collection<UUID> ids);

	/** Una cuenta desactivada libera su email, así que no cuenta. */
	Optional<Account> findByEmailAndDeactivatedAtIsNull(String email);

	/** Las que tuvieron ese email y están desactivadas, por una baja o por una invitación anulada. */
	List<Account> findByEmailAndDeactivatedAtIsNotNull(String email);

	/** Las de esos correos con ese rol y alguno de esos estados. */
	List<Account> findByEmailInAndRoleAndStatusIn(Collection<String> emails, Role role,
			Collection<AccountStatus> statuses);

	long countByStatusIn(Collection<AccountStatus> statuses);

	boolean existsByEmailAndDeactivatedAtIsNull(String email);

	/** Las cuentas vivas de un rol, ordenadas para que bloquearlas sea siempre en el mismo orden. */
	List<Account> findByRoleAndDeactivatedAtIsNullOrderById(Role role);

	Page<Account> findAll(Pageable pageable);
}
