package com.aulaquest.community.domain;

import java.time.Instant;
import java.util.UUID;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Lo que una publicación sabe hacer sola: sus estados, ocultarse, el sello y la respuesta aceptada. */
class PostTest {

	private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

	private static Post post() {
		return new Post(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Una pregunta con título", "cuerpo", NOW);
	}

	private static void assertConflict(Runnable action) {
		assertThatThrownBy(action::run).isInstanceOfSatisfying(ProblemException.class,
				e -> assertThat(e.type()).isEqualTo(ProblemType.CONFLICT));
	}

	@Test
	void nace_abierta_sin_votos_ni_respuestas() {
		Post post = post();

		assertThat(post.status()).isEqualTo(PostStatus.OPEN);
		assertThat(post.hidden()).isFalse();
		assertThat(post.deleted()).isFalse();
		assertThat(post.validated()).isFalse();
		assertThat(post.acceptedAnswerId()).isNull();
		assertThat(post.score()).isZero();
		assertThat(post.answersCount()).isZero();
		assertThat(post.commentsCount()).isZero();
		assertThat(post.lastActivityAt()).isEqualTo(NOW);
		assertThat(post.acceptsAnswers()).isTrue();
		assertThat(post.acceptsCommentsAndVotes()).isTrue();
	}

	@Test
	void cerrar_pide_una_abierta_y_reabrir_una_cerrada() {
		Post post = post();

		post.close(NOW);
		assertThat(post.status()).isEqualTo(PostStatus.CLOSED);
		assertThat(post.acceptsAnswers()).isFalse();
		assertThat(post.acceptsCommentsAndVotes()).isTrue();
		assertConflict(() -> post.close(NOW));
		post.reopen(NOW);
		assertThat(post.status()).isEqualTo(PostStatus.OPEN);
		assertConflict(() -> post.reopen(NOW));
	}

	@Test
	void bloquear_corta_respuestas_comentarios_votos_y_la_edicion_del_autor() {
		Post post = post();

		post.lock(NOW);

		assertThat(post.status()).isEqualTo(PostStatus.LOCKED);
		assertThat(post.acceptsAnswers()).isFalse();
		assertThat(post.acceptsCommentsAndVotes()).isFalse();
		assertThat(post.authorCanEdit()).isFalse();
		assertConflict(() -> post.lock(NOW));
	}

	/** El viejo la devolvía al estado que tenía antes del bloqueo ({@code PostStatusStateService.java:150-153}). */
	@Test
	void desbloquear_vuelve_al_estado_de_antes() {
		Post abierta = post();
		abierta.lock(NOW);
		abierta.unlock(NOW);
		assertThat(abierta.status()).isEqualTo(PostStatus.OPEN);

		Post cerrada = post();
		cerrada.close(NOW);
		cerrada.lock(NOW);
		cerrada.unlock(NOW);
		assertThat(cerrada.status()).isEqualTo(PostStatus.CLOSED);

		assertConflict(() -> cerrada.unlock(NOW));
		assertConflict(() -> post().unlock(NOW));
	}

	@Test
	void una_publicacion_bloqueada_no_se_cierra_ni_se_reabre() {
		Post post = post();
		post.lock(NOW);

		assertConflict(() -> post.close(NOW));
		assertConflict(() -> post.reopen(NOW));
	}

	@Test
	void ocultar_no_toca_el_estado_y_repetirlo_es_409() {
		Post post = post();
		post.close(NOW);

		post.hide(NOW);
		assertThat(post.hidden()).isTrue();
		assertThat(post.status()).isEqualTo(PostStatus.CLOSED);
		assertConflict(() -> post.hide(NOW));

		post.restore(NOW);
		assertThat(post.hidden()).isFalse();
		assertThat(post.status()).isEqualTo(PostStatus.CLOSED);
		assertConflict(() -> post.restore(NOW));
	}

	@Test
	void ocultar_y_bloquear_a_la_vez_no_se_pisan() {
		Post post = post();

		post.hide(NOW);
		post.lock(NOW);
		post.unlock(NOW);
		post.restore(NOW);

		assertThat(post.hidden()).isFalse();
		assertThat(post.status()).isEqualTo(PostStatus.OPEN);
	}

	@Test
	void aceptar_una_respuesta_la_deja_aceptada_aceptar_la_misma_la_quita_y_otra_la_reemplaza() {
		Post post = post();
		UUID una = UUID.randomUUID();
		UUID otra = UUID.randomUUID();

		assertThat(post.toggleAccepted(una)).isEqualTo(una);
		assertThat(post.acceptedAnswerId()).isEqualTo(una);
		assertThat(post.toggleAccepted(otra)).isEqualTo(otra);
		assertThat(post.acceptedAnswerId()).isEqualTo(otra);
		assertThat(post.toggleAccepted(otra)).isNull();
		assertThat(post.acceptedAnswerId()).isNull();
	}

	@Test
	void el_sello_docente_dice_si_cambio_algo() {
		Post post = post();

		assertThat(post.setValidated(true)).isTrue();
		assertThat(post.validated()).isTrue();
		assertThat(post.setValidated(true)).isFalse();
		assertThat(post.setValidated(false)).isTrue();
		assertThat(post.setValidated(false)).isFalse();
	}

	@Test
	void el_puntaje_y_los_contadores_se_suman_y_el_tope_de_comentarios_se_cuida() {
		Post post = post();

		post.addScore(2);
		post.addScore(-1);
		post.answerAdded();
		post.answerAdded();
		post.answerRemoved();
		for (int i = 0; i < 100; i++) {
			post.commentAdded(100);
		}

		assertThat(post.score()).isEqualTo(1);
		assertThat(post.answersCount()).isEqualTo(1);
		assertThat(post.commentsCount()).isEqualTo(100);
		assertThatThrownBy(() -> post.commentAdded(100)).isInstanceOf(IllegalStateException.class);
		post.commentRemoved();
		assertThat(post.commentsCount()).isEqualTo(99);
	}

	@Test
	void la_actividad_solo_avanza() {
		Post post = post();

		post.touch(NOW.plusSeconds(10));
		post.touch(NOW.plusSeconds(5));

		assertThat(post.lastActivityAt()).isEqualTo(NOW.plusSeconds(10));
	}

	@Test
	void editar_y_borrar_dejan_el_resto_como_estaba() {
		Post post = post();

		post.edit("Otro título largo", "otro cuerpo", NOW.plusSeconds(1));
		assertThat(post.title()).isEqualTo("Otro título largo");
		assertThat(post.body()).isEqualTo("otro cuerpo");
		assertThat(post.status()).isEqualTo(PostStatus.OPEN);
		post.delete(NOW.plusSeconds(2));
		assertThat(post.deleted()).isTrue();
		assertThat(post.updatedAt()).isEqualTo(NOW.plusSeconds(2));
	}
}
