package com.aulaquest.grader.client;

import java.io.IOException;
import java.net.http.HttpResponse.BodySubscriber;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

/** Deja pasar el cuerpo hasta un tope; con un byte más corta y falla, nunca lo recorta. */
final class CappedSubscriber<T> implements BodySubscriber<T> {

	private final BodySubscriber<T> delegate;
	private final long maxBytes;
	private Flow.Subscription subscription;
	private long received;
	private volatile boolean exceeded;

	CappedSubscriber(BodySubscriber<T> delegate, long maxBytes) {
		this.delegate = delegate;
		this.maxBytes = maxBytes;
	}

	boolean exceeded() {
		return exceeded;
	}

	@Override
	public CompletionStage<T> getBody() {
		return delegate.getBody();
	}

	@Override
	public void onSubscribe(Flow.Subscription upstream) {
		subscription = upstream;
		delegate.onSubscribe(upstream);
	}

	@Override
	public void onNext(List<ByteBuffer> buffers) {
		if (exceeded) {
			return;
		}
		for (ByteBuffer buffer : buffers) {
			received += buffer.remaining();
		}
		if (received > maxBytes) {
			exceeded = true;
			subscription.cancel();
			delegate.onError(new IOException("La respuesta pasa de " + maxBytes + " bytes."));
			return;
		}
		delegate.onNext(buffers);
	}

	@Override
	public void onError(Throwable failure) {
		if (!exceeded) {
			delegate.onError(failure);
		}
	}

	@Override
	public void onComplete() {
		if (!exceeded) {
			delegate.onComplete();
		}
	}
}
