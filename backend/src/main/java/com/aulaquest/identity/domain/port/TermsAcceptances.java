package com.aulaquest.identity.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.aulaquest.identity.domain.AccountStatus;
import com.aulaquest.identity.domain.TermsAcceptance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

/** Las constancias de la organización del hilo. Solo se insertan. */
public interface TermsAcceptances {

	TermsAcceptance save(TermsAcceptance acceptance);

	/** Como {@link #save}, pero ya: dos aceptaciones iguales a la vez chocan acá. */
	TermsAcceptance saveAndFlush(TermsAcceptance acceptance);

	boolean existsByAccountIdAndNumber(UUID accountId, int number);

	Page<TermsAcceptance> findByAccountId(UUID accountId, Pageable pageable);

	/** La versión más nueva que aceptó cada cuenta con esos estados; la que no aceptó ninguna no está. */
	@Query("""
			select max(t.number) from TermsAcceptance t
			where t.accountId in (select a.id from Account a where a.status in :statuses)
			group by t.accountId
			""")
	List<Integer> latestAcceptedByAccountsIn(Collection<AccountStatus> statuses);
}
