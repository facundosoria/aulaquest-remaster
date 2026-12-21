package com.aulaquest.chat.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.identity.spi.AccountSummary;
import org.springframework.stereotype.Component;

/** Los nombres de las cuentas que aparecen en una respuesta: una consulta por respuesta, no una por cuenta. */
@Component
class ChatNames {

	private final AccountDirectory accounts;

	ChatNames(AccountDirectory accounts) {
		this.accounts = accounts;
	}

	/** Las cuentas pedidas, de una vez. Una que ya no existe en la organización sale sin nombre. */
	Lookup of(Collection<UUID> ids) {
		Map<UUID, AccountSummary> found = new HashMap<>();
		if (!ids.isEmpty()) {
			accounts.findAll(ids).forEach(account -> found.put(account.id(), account));
		}
		return new Lookup(found);
	}

	record Lookup(Map<UUID, AccountSummary> found) {

		RoomDetails.Person person(UUID id) {
			AccountSummary account = found.get(id);
			return account == null ? new RoomDetails.Person(id, null, null)
					: new RoomDetails.Person(id, account.firstNames(), account.lastNames());
		}
	}
}
