package com.aulaquest.grader.container;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.github.dockerjava.transport.DockerHttpClient;

/** Un demonio de mentira para lo que no necesita Docker: anota los pedidos y contesta lo que el test diga. */
final class FakeDocker implements DockerHttpClient {

	record Answer(int status, byte[] body) {
	}

	final List<String> requests = new CopyOnWriteArrayList<>();
	private final Map<String, Runnable> hooks = new ConcurrentHashMap<>();
	String created;
	private final Map<String, Deque<Answer>> answers = new HashMap<>();

	FakeDocker() {
		on("create", 201, "{\"Id\":\"abc\"}");
		on("start", 204, "");
		on("inspect", 200, state(false, 0, false));
		on("kill", 204, "");
		on("logs", new Answer(200, new byte[0]));
		on("remove", 204, "");
	}

	static String state(boolean running, int exitCode, boolean oomKilled) {
		return "{\"State\":{\"Running\":" + running + ",\"ExitCode\":" + exitCode + ",\"OOMKilled\":" + oomKilled + "}}";
	}

	/** Un tramo de la salida, con su encabezado. */
	static byte[] frame(int stream, String text) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(bytes)) {
			byte[] payload = text.getBytes(StandardCharsets.UTF_8);
			out.write(new byte[] { (byte) stream, 0, 0, 0 });
			out.writeInt(payload.length);
			out.write(payload);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return bytes.toByteArray();
	}

	/** Reemplaza lo que contesta un paso; con varias, una por pedido y la última se repite. */
	void on(String step, Answer... next) {
		answers.put(step, new ArrayDeque<>(List.of(next)));
	}

	void on(String step, int status, String body) {
		on(step, new Answer(status, body.getBytes(StandardCharsets.UTF_8)));
	}

	/** Algo que hacer antes de contestar ese paso. */
	void before(String step, Runnable action) {
		hooks.put(step, action);
	}

	/** Los pasos pedidos, en orden. */
	List<String> steps() {
		return requests.stream().map(FakeDocker::step).toList();
	}

	private static String step(String request) {
		if (request.startsWith("DELETE ")) {
			return "remove";
		}
		String path = request.split("\\?")[0];
		String last = path.substring(path.lastIndexOf('/') + 1);
		return "json".equals(last) ? "inspect" : last;
	}

	@Override
	public Response execute(Request request) {
		String line = request.method() + " " + request.path();
		requests.add(line);
		if (step(line).equals("create")) {
			created = new String(request.bodyBytes(), StandardCharsets.UTF_8);
		}
		hooks.getOrDefault(step(line), () -> {
		}).run();
		Deque<Answer> queue = answers.get(step(line));
		Answer answer = queue.size() > 1 ? queue.poll() : queue.peek();
		return new Response() {
			@Override
			public int getStatusCode() {
				return answer.status();
			}

			@Override
			public Map<String, List<String>> getHeaders() {
				return Map.of();
			}

			@Override
			public InputStream getBody() {
				return new ByteArrayInputStream(answer.body());
			}

			@Override
			public void close() {
			}
		};
	}

	@Override
	public void close() {
	}
}
