package com.aulaquest.identity.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.aulaquest.identity.domain.Account;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Las cuentas de la organización del hilo: ninguna consulta de acá ve las de otra. */
public interface Accounts {

	Account save(Account account);

	Optional<Account> findById(UUID id);

	/** Una cuenta desactivada libera su email, así que no cuenta. */
	Optional<Account> findByEmailAndDeactivatedAtIsNull(String email);

	boolean existsByEmailAndDeactivatedAtIsNull(String email);

	Page<Account> findAll(Pageable pageable);
}
