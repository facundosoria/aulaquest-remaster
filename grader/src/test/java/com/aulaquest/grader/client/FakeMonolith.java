package com.aulaquest.grader.client;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** El monolito de mentira: un servidor HTTP del JDK que anota lo que llega y contesta lo que el test puso en fila. */
final class FakeMonolith implements AutoCloseable {

	record Received(String method, String path, Headers headers, String body) {
	}

	private interface Reply {
		void send(HttpExchange exchange) throws IOException;
	}

	final List<Received> received = new ArrayList<>();
	private final Deque<Reply> replies = new ArrayDeque<>();
	private final CountDownLatch closed = new CountDownLatch(1);
	private final ExecutorService threads = Executors.newCachedThreadPool();
	private final HttpServer server;

	FakeMonolith() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.setExecutor(threads);
		server.createContext("/", exchange -> {
			Reply reply;
			synchronized (this) {
				received.add(new Received(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
						exchange.getRequestHeaders(),
						new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
				reply = replies.poll();
			}
			if (reply == null) {
				exchange.sendResponseHeaders(418, -1);
				exchange.close();
				return;
			}
			reply.send(exchange);
		});
		server.start();
	}

	String url() {
		return "http://localhost:" + server.getAddress().getPort();
	}

	synchronized void reply(int status, byte[] body) {
		replies.add(exchange -> {
			exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
	}

	void reply(int status, String body) {
		reply(status, body.getBytes(StandardCharsets.UTF_8));
	}

	synchronized void redirect(String location) {
		replies.add(exchange -> {
			exchange.getResponseHeaders().add("Location", location);
			exchange.sendResponseHeaders(302, -1);
			exchange.close();
		});
	}

	/** Un 200 en trozos que se corta sin terminar, como hace el monolito con un archivo de más de 10 MiB. */
	synchronized void truncated(byte[] start) {
		replies.add(exchange -> {
			exchange.sendResponseHeaders(200, start.length + 1L);
			OutputStream out = exchange.getResponseBody();
			out.write(start);
			out.flush();
			exchange.close();
		});
	}

	/** Manda los encabezados y el principio, y no termina nunca. */
	synchronized void stalled() {
		replies.add(exchange -> {
			exchange.sendResponseHeaders(200, 0);
			exchange.getResponseBody().write('{');
			exchange.getResponseBody().flush();
			try {
				closed.await(30, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			exchange.close();
		});
	}

	@Override
	public void close() {
		closed.countDown();
		server.stop(0);
		threads.shutdownNow();
	}
}
