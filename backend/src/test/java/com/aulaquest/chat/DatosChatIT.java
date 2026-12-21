package com.aulaquest.chat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.aulaquest.chat.domain.Block;
import com.aulaquest.chat.domain.Message;
import com.aulaquest.chat.domain.ReadState;
import com.aulaquest.chat.domain.Report;
import com.aulaquest.chat.domain.ReportReason;
import com.aulaquest.chat.domain.ReportStatus;
import com.aulaquest.chat.domain.Room;
import com.aulaquest.chat.domain.port.Blocks;
import com.aulaquest.chat.domain.port.Messages;
import com.aulaquest.chat.domain.port.ReadStates;
import com.aulaquest.chat.domain.port.Reports;
import com.aulaquest.chat.domain.port.RowLocks;
import com.aulaquest.chat.domain.port.Rooms;
import com.aulaquest.chat.domain.rules.PairKey;
import com.aulaquest.platform.spi.tenant.TenantScope;
import com.aulaquest.testsupport.IntegrationTest;
import com.aulaquest.testsupport.TestOrganizations;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Las tablas de {@code chat} contra una base de verdad: lo que las entities guardan y leen, y cada único y {@code CHECK}
 * de la migración (los de forma de la sala, los únicos parciales, el largo del texto). Hibernate valida el esquema al
 * arrancar; esto prueba que lo que el esquema promete se cumple.
 */
@IntegrationTest
class DatosChatIT {

	private static final Instant AHORA = Instant.parse("2026-12-21T12:00:00Z");
	private static final UUID BAJO = UUID.fromString("00000000-0000-0000-0000-00000000000a");
	private static final UUID ALTO = UUID.fromString("ffffffff-ffff-ffff-ffff-fffffffffff0");

	private final TestOrganizations organizations;
	private final Rooms rooms;
	private final Messages messages;
	private final ReadStates readStates;
	private final Blocks blocks;
	private final Reports reports;
	private final RowLocks locks;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;

	@Autowired
	DatosChatIT(TestOrganizations organizations, Rooms rooms, Messages messages, ReadStates readStates, Blocks blocks,
			Reports reports, RowLocks locks, JdbcTemplate jdbc, PlatformTransactionManager transactions) {
		this.organizations = organizations;
		this.rooms = rooms;
		this.messages = messages;
		this.readStates = readStates;
		this.blocks = blocks;
		this.reports = reports;
		this.locks = locks;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(transactions);
	}

	private <T> T en(UUID organizacion, java.util.function.Supplier<T> trabajo) {
		return TenantScope.call(organizacion, () -> transaction.execute(status -> trabajo.get()));
	}

	private void assertChoca(UUID organizacion, Runnable trabajo) {
		assertThatThrownBy(() -> en(organizacion, () -> {
			trabajo.run();
			return null;
		})).isInstanceOf(DataIntegrityViolationException.class);
	}

	private Room salaDeCohorte(UUID organizacion) {
		return en(organizacion, () -> rooms.saveAndFlush(Room.forCohort(UUID.randomUUID(), AHORA)));
	}

	// --- las salas ----------------------------------------------------------------------------------------------------

	@Test
	void una_sala_de_cohorte_y_un_directo_se_guardan_y_se_leen() {
		UUID org = organizations.create().id();
		UUID cohorte = UUID.randomUUID();

		Room sala = en(org, () -> rooms.saveAndFlush(Room.forCohort(cohorte, AHORA)));
		// El par con los dos extremos: con el orden con signo de Java el CHECK de la tabla lo rechazaría.
		PairKey par = PairKey.of(ALTO, BAJO);
		Room directo = en(org, () -> rooms.saveAndFlush(Room.direct(par, AHORA)));

		assertThat(en(org, () -> rooms.findByCohortId(cohorte))).get().extracting(Room::id).isEqualTo(sala.id());
		assertThat(en(org, () -> rooms.findByAccountLowAndAccountHigh(par.low(), par.high()))).get()
				.extracting(Room::id).isEqualTo(directo.id());
		assertThat(en(org, () -> rooms.findById(directo.id()).orElseThrow().pair())).isEqualTo(par);
	}

	@Test
	void una_sala_de_otra_organizacion_no_se_ve_ni_por_su_id() {
		UUID orgA = organizations.create().id();
		UUID orgB = organizations.create().id();
		Room sala = salaDeCohorte(orgA);

		assertThat(en(orgB, () -> rooms.findById(sala.id()))).isEmpty();
		assertThat(en(orgB, () -> rooms.findByCohortId(sala.cohortId()))).isEmpty();
	}

	@Test
	void dos_salas_de_la_misma_cohorte_o_del_mismo_par_chocan() {
		UUID org = organizations.create().id();
		Room sala = salaDeCohorte(org);
		PairKey par = PairKey.of(UUID.randomUUID(), UUID.randomUUID());
		en(org, () -> rooms.saveAndFlush(Room.direct(par, AHORA)));

		assertChoca(org, () -> rooms.saveAndFlush(Room.forCohort(sala.cohortId(), AHORA)));
		assertChoca(org, () -> rooms.saveAndFlush(Room.direct(par, AHORA)));
	}

	@Test
	void la_forma_de_la_sala_la_cuida_la_base() {
		UUID org = organizations.create().id();
		String insertar = "insert into chat_room (id, organization_id, kind, cohort_id, account_low, account_high, last_seq,"
				+ " created_at) values (?, ?, ?, ?, ?, ?, 0, now())";

		// Un directo con el par al revés, una sala de cohorte con cuentas y un directo con cohorte: ninguno entra.
		assertThatThrownBy(() -> jdbc.update(insertar, UUID.randomUUID(), org, "DIRECT", null, ALTO, BAJO))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(insertar, UUID.randomUUID(), org, "DIRECT", null, BAJO, BAJO))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(insertar, UUID.randomUUID(), org, "COHORT", UUID.randomUUID(), BAJO, ALTO))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(insertar, UUID.randomUUID(), org, "DIRECT", UUID.randomUUID(), BAJO, ALTO))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(insertar, UUID.randomUUID(), org, "COHORT", null, null, null))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(insertar, UUID.randomUUID(), org, "OTRA", UUID.randomUUID(), null, null))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(jdbc.update(insertar, UUID.randomUUID(), org, "DIRECT", null, BAJO, ALTO)).isEqualTo(1);
	}

	@Test
	void la_sala_bloqueada_se_lee_de_la_base_aunque_ya_estuviera_cargada() {
		UUID org = organizations.create().id();
		Room sala = salaDeCohorte(org);

		long[] visto = en(org, () -> {
			Room cargada = rooms.findById(sala.id()).orElseThrow();
			long antes = cargada.lastSeq();
			jdbc.update("update chat_room set last_seq = 7 where id = ?", sala.id());
			return new long[] {antes, locks.lockRoom(sala.id()).orElseThrow().lastSeq()};
		});

		assertThat(visto).as("lo que tenía cargado y lo que ve después de bloquear").containsExactly(0, 7);
		assertThat(en(org, () -> locks.lockRoom(UUID.randomUUID()))).isEmpty();
	}

	@Test
	void una_sala_ajena_no_se_bloquea() {
		UUID orgA = organizations.create().id();
		UUID orgB = organizations.create().id();
		Room sala = salaDeCohorte(orgA);

		assertThat(en(orgB, () -> locks.lockRoom(sala.id()))).isEmpty();
	}

	// --- los mensajes -------------------------------------------------------------------------------------------------

	private Message mensaje(UUID org, Room sala, long seq, UUID autor, String texto, String idPropio) {
		return en(org, () -> messages.saveAndFlush(new Message(sala.id(), seq, autor, texto, idPropio, AHORA.plusSeconds(seq))));
	}

	@Test
	void el_texto_llega_a_2000_caracteres_en_cualquier_escritura_y_vuelve_igual() {
		UUID org = organizations.create().id();
		Room sala = salaDeCohorte(org);
		UUID autor = UUID.randomUUID();
		String emojis = "😀".repeat(2_000);
		String hangul = "한".repeat(2_000);

		Message m1 = mensaje(org, sala, 1, autor, emojis, null);
		Message m2 = mensaje(org, sala, 2, autor, hangul, null);

		assertThat(en(org, () -> messages.findById(m1.id()).orElseThrow().body())).isEqualTo(emojis);
		assertThat(en(org, () -> messages.findById(m2.id()).orElseThrow().body())).isEqualTo(hangul);
		// La entity ya no deja pasar 2.001; la columna tampoco, aunque se escriba por otro camino.
		assertThatThrownBy(() -> jdbc.update("insert into chat_message (id, organization_id, room_id, seq, author_id, body,"
				+ " hidden, sent_at) values (?, ?, ?, 3, ?, ?, false, now())", UUID.randomUUID(), org, sala.id(), autor,
				"a".repeat(2_001))).isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update("insert into chat_message (id, organization_id, room_id, seq, author_id, body,"
				+ " hidden, sent_at) values (?, ?, ?, 3, ?, '', false, now())", UUID.randomUUID(), org, sala.id(), autor))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void un_numero_repetido_en_la_sala_choca_y_en_otra_sala_no() {
		UUID org = organizations.create().id();
		Room sala = salaDeCohorte(org);
		Room otra = salaDeCohorte(org);
		UUID autor = UUID.randomUUID();
		mensaje(org, sala, 1, autor, "uno", null);

		assertChoca(org, () -> messages.saveAndFlush(new Message(sala.id(), 1, autor, "otro", null, AHORA)));
		mensaje(org, otra, 1, autor, "en otra sala", null);
	}

	@Test
	void el_id_propio_es_unico_por_sala_y_autor_y_sin_id_no_choca() {
		UUID org = organizations.create().id();
		Room sala = salaDeCohorte(org);
		UUID autor = UUID.randomUUID();
		mensaje(org, sala, 1, autor, "uno", "abc");
		mensaje(org, sala, 2, autor, "sin id", null);
		mensaje(org, sala, 3, autor, "sin id otra vez", null);
		mensaje(org, sala, 4, UUID.randomUUID(), "otro autor, mismo id", "abc");

		assertChoca(org, () -> messages.saveAndFlush(new Message(sala.id(), 5, autor, "repetido", "abc", AHORA)));
		assertThat(en(org, () -> messages.findByRoomIdAndAuthorIdAndClientMessageId(sala.id(), autor, "abc"))).get()
				.extracting(Message::seq).isEqualTo(1L);
	}

	@Test
	void los_mensajes_se_piden_por_numero_en_los_dos_sentidos() {
		UUID org = organizations.create().id();
		Room sala = salaDeCohorte(org);
		UUID autor = UUID.randomUUID();
		for (long seq = 1; seq <= 120; seq++) {
			mensaje(org, sala, seq, autor, "mensaje " + seq, null);
		}

		List<Long> ultimos = en(org, () -> messages.findByRoomIdOrderBySeqDesc(sala.id(), Limit.of(50)).stream()
				.map(Message::seq).toList());
		List<Long> siguientes = en(org, () -> messages.findByRoomIdAndSeqGreaterThanOrderBySeqAsc(sala.id(), 115, Limit.of(50))
				.stream().map(Message::seq).toList());
		List<Long> anteriores = en(org, () -> messages.findByRoomIdAndSeqLessThanOrderBySeqDesc(sala.id(), 5, Limit.of(50))
				.stream().map(Message::seq).toList());

		assertThat(ultimos).hasSize(50).startsWith(120L, 119L).endsWith(71L);
		assertThat(siguientes).containsExactly(116L, 117L, 118L, 119L, 120L);
		assertThat(anteriores).containsExactly(4L, 3L, 2L, 1L);
	}

	@Test
	void los_mensajes_de_una_cuenta_despues_de_una_hora_salen_por_su_indice() {
		UUID org = organizations.create().id();
		Room sala = salaDeCohorte(org);
		UUID autor = UUID.randomUUID();
		for (long seq = 1; seq <= 12; seq++) {
			mensaje(org, sala, seq, autor, "mensaje " + seq, null);
		}
		mensaje(org, sala, 13, UUID.randomUUID(), "de otro", null);

		List<Long> recientes = en(org, () -> messages.findByAuthorIdAndSentAtAfterOrderBySentAtDesc(autor,
				AHORA.plusSeconds(2), Limit.of(10)).stream().map(Message::seq).toList());

		assertThat(recientes).containsExactly(12L, 11L, 10L, 9L, 8L, 7L, 6L, 5L, 4L, 3L);
	}

	// --- lo leído, los bloqueos y los reportes -------------------------------------------------------------------------

	@Test
	void la_marca_de_lectura_es_una_por_sala_y_cuenta() {
		UUID org = organizations.create().id();
		Room sala = salaDeCohorte(org);
		UUID cuenta = UUID.randomUUID();
		en(org, () -> readStates.saveAndFlush(new ReadState(sala.id(), cuenta, 4, AHORA)));

		assertChoca(org, () -> readStates.saveAndFlush(new ReadState(sala.id(), cuenta, 9, AHORA)));
		en(org, () -> {
			ReadState marca = readStates.findByRoomIdAndAccountId(sala.id(), cuenta).orElseThrow();
			marca.advanceTo(8, AHORA.plusSeconds(1));
			return null;
		});
		assertThat(en(org, () -> readStates.findByRoomIdAndAccountId(sala.id(), cuenta))).get()
				.extracting(ReadState::lastReadSeq).isEqualTo(8L);
		assertThat(en(org, () -> readStates.findByRoomIdAndAccountId(sala.id(), UUID.randomUUID()))).isEmpty();
	}

	@Test
	void un_bloqueo_es_unico_por_par_dirigido_y_no_hay_autobloqueo() {
		UUID org = organizations.create().id();
		UUID a = UUID.randomUUID();
		UUID b = UUID.randomUUID();
		en(org, () -> blocks.saveAndFlush(new Block(a, b, AHORA)));

		assertChoca(org, () -> blocks.saveAndFlush(new Block(a, b, AHORA)));
		en(org, () -> blocks.saveAndFlush(new Block(b, a, AHORA)));
		assertThatThrownBy(() -> jdbc.update("insert into chat_block (id, organization_id, blocker_id, blocked_id, created_at)"
				+ " values (?, ?, ?, ?, now())", UUID.randomUUID(), org, a, a)).isInstanceOf(DataIntegrityViolationException.class);
		assertThat(en(org, () -> blocks.countByBlockerId(a))).isEqualTo(1);
		assertThat(en(org, () -> blocks.findByBlockerIdOrderByCreatedAtDescIdDesc(b))).hasSize(1);
		en(org, () -> {
			blocks.delete(blocks.findByBlockerIdAndBlockedId(a, b).orElseThrow());
			return null;
		});
		assertThat(en(org, () -> blocks.findByBlockerIdAndBlockedId(a, b))).isEmpty();
	}

	@Test
	void un_miembro_no_tiene_dos_reportes_pendientes_del_mismo_mensaje_pero_si_uno_nuevo_tras_resolverlo() {
		UUID org = organizations.create().id();
		Room sala = salaDeCohorte(org);
		UUID autor = UUID.randomUUID();
		Message mensaje = mensaje(org, sala, 1, autor, "mal", null);
		UUID reporta = UUID.randomUUID();
		UUID moderador = UUID.randomUUID();
		Report primero = en(org, () -> reports.saveAndFlush(new Report(sala.id(), sala.cohortId(), mensaje.id(), reporta,
				ReportReason.SPAM, null, AHORA)));

		assertChoca(org, () -> reports.saveAndFlush(new Report(sala.id(), sala.cohortId(), mensaje.id(), reporta,
				ReportReason.OFFENSIVE, null, AHORA)));
		en(org, () -> {
			reports.saveAndFlush(new Report(sala.id(), sala.cohortId(), mensaje.id(), UUID.randomUUID(),
					ReportReason.SPAM, null, AHORA));
			return null;
		});
		en(org, () -> {
			reports.findById(primero.id()).orElseThrow().close(ReportStatus.RESOLVED, "listo", moderador, AHORA.plusSeconds(1));
			return null;
		});

		en(org, () -> reports.saveAndFlush(new Report(sala.id(), sala.cohortId(), mensaje.id(), reporta,
				ReportReason.SPAM, null, AHORA.plusSeconds(2))));
		assertThat(en(org, () -> reports.existsByReporterIdAndMessageIdAndStatus(reporta, mensaje.id(), ReportStatus.PENDING)))
				.isTrue();
	}

	@Test
	void la_base_cuida_que_un_reporte_resuelto_tenga_quien_y_cuando() {
		UUID org = organizations.create().id();
		Room sala = salaDeCohorte(org);
		Message mensaje = mensaje(org, sala, 1, UUID.randomUUID(), "mal", null);
		String insertar = "insert into chat_report (id, organization_id, room_id, cohort_id, message_id, reporter_id, reason,"
				+ " comment, status, resolution_notes, resolved_by, resolved_at, created_at)"
				+ " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())";

		assertThatThrownBy(() -> jdbc.update(insertar, UUID.randomUUID(), org, sala.id(), sala.cohortId(), mensaje.id(),
				UUID.randomUUID(), "SPAM", null, "RESOLVED", null, null, null)).isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(insertar, UUID.randomUUID(), org, sala.id(), sala.cohortId(), mensaje.id(),
				UUID.randomUUID(), "OTHER", null, "PENDING", null, null, null)).isInstanceOf(DataIntegrityViolationException.class);
	}
}
