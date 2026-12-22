package com.aulaquest.grader.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Flow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Los momentos en que el plazo puede vencer, puestos a mano: acá no hay hilos ni suerte. */
class FileBodyTest {

	@TempDir
	Path dir;

	private static final class Upstream implements Flow.Subscription {
		private boolean cancelled;

		@Override
		public void request(long n) {
		}

		@Override
		public void cancel() {
			cancelled = true;
		}
	}

	private static List<ByteBuffer> bytes() {
		return List.of(ByteBuffer.wrap(new byte[] { 1, 2 }));
	}

	@Test
	void descartado_antes_de_que_lleguen_los_encabezados_no_crea_el_archivo() throws Exception {
		Path target = dir.resolve("source.tar");
		FileBody body = new FileBody(target);
		Upstream upstream = new Upstream();

		body.discard();
		body.onSubscribe(upstream);
		body.onNext(bytes());
		body.onComplete();

		assertThat(target).doesNotExist();
		assertThat(upstream.cancelled).isTrue();
	}

	@Test
	void descartado_en_medio_de_la_escritura_se_borra_y_lo_que_sigue_llegando_no_lo_recrea() throws Exception {
		Path target = dir.resolve("source.tar");
		FileBody body = new FileBody(target);
		body.onSubscribe(new Upstream());
		body.onNext(bytes());
		assertThat(target).exists();

		body.discard();
		assertThat(target).doesNotExist();
		body.onNext(bytes());
		body.onComplete();

		assertThat(target).doesNotExist();
	}

	@Test
	void descartar_no_borra_un_archivo_que_no_creo() throws Exception {
		Path target = Files.writeString(dir.resolve("source.tar"), "ajeno");
		FileBody body = new FileBody(target);
		body.onSubscribe(new Upstream());

		body.discard();

		assertThat(target).hasContent("ajeno");
		assertThat(body.getBody().toCompletableFuture()).isCompletedExceptionally();
	}
}
