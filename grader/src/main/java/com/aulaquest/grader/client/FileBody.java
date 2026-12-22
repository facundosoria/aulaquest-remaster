package com.aulaquest.grader.client;

import java.io.IOException;
import java.net.http.HttpResponse.BodySubscriber;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

/**
 * El cuerpo de una respuesta escrito en un archivo nuevo, que se puede descartar en cualquier momento. Cancelar el
 * pedido no espera a quien escribe: el cliente HTTP puede seguir entregando, o recién crear el archivo, después del
 * plazo. Por eso crear, escribir y {@link #discard()} van bajo el mismo candado: al volver de {@code discard} no hay
 * una escritura a medias y nada más se crea ni se escribe.
 */
final class FileBody implements BodySubscriber<Path> {

	private final Path target;
	private final CompletableFuture<Path> body = new CompletableFuture<>();
	private Flow.Subscription subscription;
	private FileChannel channel;
	private boolean created;
	private boolean discarded;

	FileBody(Path target) {
		this.target = target;
	}

	/** Cierra y borra lo que este cuerpo haya creado; un archivo que ya estaba no se toca. */
	synchronized void discard() throws IOException {
		discarded = true;
		close();
		if (created) {
			Files.deleteIfExists(target);
			created = false;
		}
	}

	@Override
	public CompletionStage<Path> getBody() {
		return body;
	}

	@Override
	public synchronized void onSubscribe(Flow.Subscription upstream) {
		subscription = upstream;
		if (discarded) {
			upstream.cancel();
			return;
		}
		try {
			channel = FileChannel.open(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
			created = true;
		} catch (IOException e) {
			fail(e);
			return;
		}
		upstream.request(1);
	}

	@Override
	public synchronized void onNext(List<ByteBuffer> buffers) {
		if (channel == null) {
			return;
		}
		try {
			for (ByteBuffer buffer : buffers) {
				while (buffer.hasRemaining()) {
					channel.write(buffer);
				}
			}
		} catch (IOException e) {
			fail(e);
			return;
		}
		subscription.request(1);
	}

	@Override
	public synchronized void onError(Throwable failure) {
		try {
			close();
		} catch (IOException e) {
			failure.addSuppressed(e);
		}
		body.completeExceptionally(failure);
	}

	@Override
	public synchronized void onComplete() {
		try {
			close();
			body.complete(target);
		} catch (IOException e) {
			body.completeExceptionally(e);
		}
	}

	private void fail(IOException failure) {
		subscription.cancel();
		onError(failure);
	}

	private void close() throws IOException {
		FileChannel open = channel;
		channel = null;
		if (open != null) {
			open.close();
		}
	}
}
