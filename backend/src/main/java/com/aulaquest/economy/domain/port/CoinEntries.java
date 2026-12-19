package com.aulaquest.economy.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aulaquest.economy.domain.CoinEntry;
import com.aulaquest.economy.domain.CoinEntryType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;

/** El libro de monedas de la organización del hilo. Solo se agrega: nadie cambia ni borra un asiento. */
public interface CoinEntries {

	CoinEntry saveAndFlush(CoinEntry entry);

	Optional<CoinEntry> findById(UUID id);

	/** El asiento que ya causó esa referencia en la cuenta, si hay. */
	Optional<CoinEntry> findByAccountIdAndTypeAndReferenceId(UUID accountId, CoinEntryType type, UUID referenceId);

	/** Los asientos de un ajuste: uno por alumno que lo recibió. */
	List<CoinEntry> findByTypeInAndReferenceId(Collection<CoinEntryType> types, UUID referenceId);

	/** Las anulaciones con ese id, en cualquier cuenta de la organización (una, salvo un id reusado). */
	List<CoinEntry> findByTypeAndReferenceId(CoinEntryType type, UUID referenceId);

	boolean existsByReversalOf(UUID entryId);

	Page<CoinEntry> findByAccountId(UUID accountId, Pageable pageable);

	/** De esos asientos, los que ya están anulados. */
	@Query("select e.reversalOf from CoinEntry e where e.reversalOf in :ids")
	List<UUID> findReversed(Collection<UUID> ids);
}
