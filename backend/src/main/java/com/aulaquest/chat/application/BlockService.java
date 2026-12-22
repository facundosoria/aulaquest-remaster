package com.aulaquest.chat.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.aulaquest.chat.domain.Block;
import com.aulaquest.chat.domain.BlockOwner;
import com.aulaquest.chat.domain.port.BlockOwners;
import com.aulaquest.chat.domain.port.Blocks;
import com.aulaquest.chat.domain.port.RowLocks;
import com.aulaquest.identity.spi.AccountDirectory;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.security.AuthenticatedUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Los bloqueos de una cuenta: bloquear a otra, desbloquearla y ver a quién bloqueó. Mientras dure un bloqueo, en
 * cualquier sentido, ninguna de las dos cuentas abre un directo con la otra ni le escribe en el que ya tienen; la
 * sala de la cohorte no cambia. Quien se desbloquea es quien bloqueó: lo que otra cuenta bloqueó a quien pide ni se
 * ve ni se toca.
 *
 * <p><b>Fila que bloquea:</b> {@code chat_block_owner} de quien bloquea ({@code FOR UPDATE}, releída), tanto al
 * bloquear como al desbloquear: ordena las altas y bajas de una misma cuenta, así cuenta los bloqueos que tiene después
 * de esperar y el tope de {@value Block#MAX_PER_ACCOUNT} no se pasa por dos pedidos a la vez. La fila se crea, la
 * primera vez, en su transacción ({@code REQUIRES_NEW}); si dos la crean a la vez, la segunda pierde contra la clave y
 * usa la de la otra. La hora se toma después del bloqueo. Bloquear a quien ya se bloqueó no hace nada (204).
 */
@Service
public class BlockService {

	private final Blocks blocks;
	private final BlockOwners owners;
	private final RowLocks locks;
	private final AccountDirectory accounts;
	private final ChatNames names;
	private final Clock clock;
	private final TransactionTemplate transaction;
	private final TransactionTemplate ownTransaction;
	private final TransactionTemplate readOnly;

	public BlockService(Blocks blocks, BlockOwners owners, RowLocks locks, AccountDirectory accounts, ChatNames names,
			Clock clock, PlatformTransactionManager transactions) {
		this.blocks = blocks;
		this.owners = owners;
		this.locks = locks;
		this.accounts = accounts;
		this.names = names;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactions);
		this.ownTransaction = new TransactionTemplate(transactions);
		this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.readOnly = new TransactionTemplate(transactions);
		this.readOnly.setReadOnly(true);
	}

	/** A quién bloqueó quien pide, el último primero. */
	public List<BlockDetails> list(AuthenticatedUser user) {
		return readOnly.execute(status -> {
			List<Block> mine = blocks.findByBlockerIdOrderByCreatedAtDescIdDesc(user.accountId());
			ChatNames.Lookup people = names.of(mine.stream().map(Block::blockedId).toList());
			return mine.stream().map(block -> {
				RoomDetails.Person person = people.person(block.blockedId());
				return new BlockDetails(block.blockedId(), person.firstNames(), person.lastNames(), block.createdAt());
			}).toList();
		});
	}

	/** Bloquea a la cuenta. Con uno mismo, 400; con una que no es de la organización, 404; con 500 ya, 409. */
	public void block(AuthenticatedUser user, UUID targetId) {
		UUID me = user.accountId();
		requireOther(me, targetId);
		if (readOnly.execute(status -> accounts.find(targetId)).isEmpty()) {
			throw new ProblemException(ProblemType.NOT_FOUND, "No existe esa cuenta.");
		}
		ensureOwner(me);
		transaction.executeWithoutResult(status -> {
			locks.lockBlockOwner(me).orElseThrow();
			if (blocks.findByBlockerIdAndBlockedId(me, targetId).isPresent()) {
				return;
			}
			if (blocks.countByBlockerId(me) >= Block.MAX_PER_ACCOUNT) {
				throw new ProblemException(ProblemType.CONFLICT,
						"Se pueden bloquear hasta " + Block.MAX_PER_ACCOUNT + " cuentas.");
			}
			blocks.saveAndFlush(new Block(me, targetId, clock.instant()));
		});
	}

	/** Desbloquea a la cuenta. Si no estaba bloqueada, no hace nada. */
	public void unblock(AuthenticatedUser user, UUID targetId) {
		UUID me = user.accountId();
		requireOther(me, targetId);
		if (owners.findById(me).isEmpty()) {
			return;
		}
		transaction.executeWithoutResult(status -> {
			locks.lockBlockOwner(me).orElseThrow();
			blocks.findByBlockerIdAndBlockedId(me, targetId).ifPresent(blocks::delete);
		});
	}

	private static void requireOther(UUID me, UUID targetId) {
		if (targetId == null) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Falta la cuenta.");
		}
		if (me.equals(targetId)) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "Nadie se bloquea a sí mismo.");
		}
	}

	private void ensureOwner(UUID accountId) {
		if (owners.findById(accountId).isPresent()) {
			return;
		}
		try {
			ownTransaction.executeWithoutResult(status -> owners.saveAndFlush(new BlockOwner(accountId, clock.instant())));
		}
		catch (DataIntegrityViolationException createdByAnother) {
			// La creó otro pedido de la misma cuenta a la vez: existe, y se bloquea abajo.
		}
	}
}
