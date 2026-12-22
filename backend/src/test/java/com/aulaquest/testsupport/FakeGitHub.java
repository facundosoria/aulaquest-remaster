package com.aulaquest.testsupport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.zip.GZIPOutputStream;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * GitHub, de mentira: un servidor HTTP con los endpoints que usa el adaptador de {@code practical} y los repositorios en
 * memoria. Es el sistema externo, no un mock de algo propio. Como GitHub, no deja pasar un pedido con un token vencido,
 * de otro repositorio o sin el permiso, y rechaza un {@code main} que no avanza.
 *
 * <p>Anota cada pedido y cada token que se le pide, y {@link #secrets()} da todo lo que no tiene que aparecer en ningún
 * lado. Falla a pedido: {@link #failing}, {@link #answering}, {@link #slowToAnswer}, {@link #slowBody}.
 */
public final class FakeGitHub implements AutoCloseable {

	public static final String APP_ID = "424242";
	public static final String APP_SLUG = "aulaquest-de-prueba";
	public static final String CLIENT_ID = "Iv1.deprueba";

	/** Una por corrida: generarla tarda. */
	private static final KeyPair APP_KEY = generateKey();

	private static final Duration TOKEN_LIFETIME = Duration.ofHours(1);
	private static final JsonMapper JSON = JsonMapper.shared();

	/** @param repositories los que nombra el pedido; vacío si no nombra ninguno, que son todos */
	public record TokenRequest(long installationId, List<String> repositories, Map<String, String> permissions) {
	}

	/** @param authorization el encabezado, o {@code null} si no vino */
	public record Request(String method, String path, String authorization) {
	}

	public record Commit(String sha, List<String> parents, String message, String authorName, String authorEmail,
			String committerName, String committerEmail, Map<String, byte[]> files) {
	}

	/** Lo que se le hace a un pedido en lugar de contestarlo bien. */
	@FunctionalInterface
	public interface Fault {
		void handle(HttpExchange exchange) throws IOException;
	}

	private record Issued(long installationId, List<String> repositories, Map<String, String> permissions,
			Instant expiresAt) {
	}

	private record Installation(String login, String type, long accountId, boolean suspended) {
	}

	/** La persona de un {@code code}: las instalaciones que ve y su rol en cada organización. */
	private record User(List<Long> installations, Map<String, String> roles) {
	}

	private record Entry(String mode, String sha) {
	}

	private record StoredCommit(String tree, List<String> parents, JsonNode request) {
	}

	private static final class Repository {
		private final String visibility;
		private final boolean template;
		private final Map<String, byte[]> blobs = new HashMap<>();
		private final Map<String, TreeMap<String, Entry>> trees = new HashMap<>();
		private final Map<String, StoredCommit> commits = new HashMap<>();
		private final Map<String, String> branches = new TreeMap<>();

		private Repository(String visibility, boolean template) {
			this.visibility = visibility;
			this.template = template;
		}
	}

	private static final class Refused extends RuntimeException {
		private final int status;

		private Refused(int status) {
			super("status " + status);
			this.status = status;
		}
	}

	private final Clock clock;
	private final HttpServer server;
	private final ExecutorService threads = Executors.newCachedThreadPool(task -> {
		Thread thread = new Thread(task, "fake-github");
		thread.setDaemon(true);
		return thread;
	});
	private final CountDownLatch closed = new CountDownLatch(1);
	private final String clientSecret = "cs_" + random();

	private final Map<Long, Installation> installations = new ConcurrentHashMap<>();
	private final Map<String, User> codes = new ConcurrentHashMap<>();
	private final Map<String, User> userTokens = new ConcurrentHashMap<>();
	private volatile boolean withoutMembersPermission;
	private final Map<String, Issued> tokens = new ConcurrentHashMap<>();
	private final List<String> secrets = new CopyOnWriteArrayList<>();
	private final List<TokenRequest> tokenRequests = new CopyOnWriteArrayList<>();
	private final List<Request> requests = new CopyOnWriteArrayList<>();
	private final Map<String, Repository> repositories = new HashMap<>();
	private final Map<String, Fault> faults = new ConcurrentHashMap<>();
	private final Map<String, Runnable> actions = new ConcurrentHashMap<>();
	private volatile String downloadLocation;
	private volatile Instant announcedExpiry;
	private volatile boolean truncatedTrees;

	/** @param clock con el que vencen los tokens que emite */
	public FakeGitHub(Clock clock) {
		this.clock = clock;
		secrets.add(clientSecret);
		// El principio es igual en todas las claves de este largo: lo que la delata es lo de adentro.
		secrets.add(Base64.getEncoder().encodeToString(APP_KEY.getPrivate().getEncoded()).substring(100, 160));
		try {
			server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		server.setExecutor(threads);
		server.createContext("/", this::handle);
		server.start();
	}

	@Override
	public void close() {
		closed.countDown();
		server.stop(0);
		threads.shutdownNow();
	}

	// --- Lo que prepara un test ---

	/** Las propiedades {@code aulaquest.practical.github.*} que apuntan a este servidor. */
	public Map<String, String> properties() {
		Map<String, String> properties = new LinkedHashMap<>();
		properties.put("app-id", APP_ID);
		properties.put("app-slug", APP_SLUG);
		properties.put("client-id", CLIENT_ID);
		properties.put("client-secret", clientSecret);
		properties.put("private-key", privateKeyPem());
		properties.put("api-url", url());
		properties.put("web-url", url());
		properties.put("download-hosts", "localhost");
		properties.put("allow-insecure-localhost", "true");
		return properties.entrySet().stream().collect(Collectors.toMap(
				entry -> "aulaquest.practical.github." + entry.getKey(), Map.Entry::getValue));
	}

	public String url() {
		return "http://localhost:" + server.getAddress().getPort();
	}

	/** PKCS#8. */
	public static String privateKeyPem() {
		return pem("PRIVATE KEY", APP_KEY.getPrivate().getEncoded());
	}

	/** PKCS#1, como la descarga GitHub: es lo que va adentro de PKCS#8, después de 26 bytes para una clave de 2048 bits. */
	public static String privateKeyPkcs1Pem() {
		byte[] pkcs8 = APP_KEY.getPrivate().getEncoded();
		return pem("RSA PRIVATE KEY", Arrays.copyOfRange(pkcs8, 26, pkcs8.length));
	}

	public static String pem(String type, byte[] der) {
		return "-----BEGIN " + type + "-----\n" + Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(der)
				+ "\n-----END " + type + "-----\n";
	}

	/** @param type {@code Organization} o {@code User} */
	public void installation(long id, String login, String type) {
		installation(id, login, type, accountId(login));
	}

	/** Lo mismo con el id de la cuenta: para una que cambió de nombre, u otra que tomó el nombre viejo. */
	public void installation(long id, String login, String type, long accountId) {
		installations.put(id, new Installation(login, type, accountId, false));
	}

	/** El id de cuenta que se le pone a un nombre si no se dice otro. */
	public static long accountId(String login) {
		return 1 + (login.toLowerCase(Locale.ROOT).hashCode() & 0x7fffffffL);
	}

	public void suspend(long installationId) {
		installations.computeIfPresent(installationId,
				(id, found) -> new Installation(found.login(), found.type(), found.accountId(), true));
	}

	/** Un {@code code} de un solo uso, de una persona que ve esas instalaciones. */
	public String code(Long... visibleInstallations) {
		return code(Map.of(), visibleInstallations);
	}

	/**
	 * Lo mismo, con su rol en cada organización de GitHub: {@code admin}, {@code member}, o con {@code pending:} delante
	 * ({@code pending:admin}) para una invitación sin aceptar.
	 */
	public String code(Map<String, String> roles, Long... visibleInstallations) {
		String code = "code_" + random();
		codes.put(code, new User(List.of(visibleInstallations), Map.copyOf(roles)));
		secrets.add(code);
		return code;
	}

	/** @param visibility {@code private}, {@code public} o {@code internal} */
	public synchronized void repository(String fullName, String visibility, boolean template) {
		repositories.put(fullName.toLowerCase(Locale.ROOT), new Repository(visibility, template));
	}

	/** Un commit con exactamente esos archivos sobre la rama, que se crea si no está. */
	public String commit(String fullName, String branch, Map<String, String> files) {
		Map<String, String> modes = files.keySet().stream().collect(Collectors.toMap(path -> path, path -> "100644"));
		return commit(fullName, branch, files, modes);
	}

	/** @param modes el modo de Git de cada archivo ({@code 100755}, {@code 120000}) */
	public synchronized String commit(String fullName, String branch, Map<String, String> files, Map<String, String> modes) {
		Repository repository = repository(fullName);
		TreeMap<String, Entry> tree = new TreeMap<>();
		files.forEach((path, content) -> tree.put(path,
				new Entry(modes.get(path), storeBlob(repository, content.getBytes(StandardCharsets.UTF_8)))));
		List<String> parents = repository.branches.containsKey(branch) ? List.of(repository.branches.get(branch)) : List.of();
		JsonNode request = JSON.valueToTree(Map.of("message", "De la prueba",
				"author", Map.of("name", "Docente", "email", "docente@aulaquest.test"),
				"committer", Map.of("name", "Docente", "email", "docente@aulaquest.test")));
		String sha = storeCommit(repository, storeTree(repository, tree), parents, request);
		repository.branches.put(branch, sha);
		return sha;
	}

	// --- Las fallas ---

	/** Los pedidos cuya ruta contiene {@code path} contestan ese status, con todos los secretos en el cuerpo. */
	public void failing(String path, int status) {
		faults.put(path, exchange -> answer(exchange, status, JSON.writeValueAsBytes(Map.of(
				"message", "Error con " + String.join(" ", secrets),
				"authorization", String.valueOf(exchange.getRequestHeaders().getFirst("Authorization"))))));
	}

	/** Contestan ese cuerpo, tal cual. */
	public void answering(String path, int status, byte[] body) {
		faults.put(path, exchange -> answer(exchange, status, body));
	}

	/** No contestan nada. */
	public void slowToAnswer(String path) {
		faults.put(path, exchange -> untilClosed());
	}

	/** Contestan los encabezados y un pedazo del cuerpo, y nunca el resto. */
	public void slowBody(String path) {
		faults.put(path, exchange -> {
			exchange.sendResponseHeaders(200, 0);
			exchange.getResponseBody().write("{\"message\": ".getBytes(StandardCharsets.UTF_8));
			exchange.getResponseBody().flush();
			untilClosed();
		});
	}

	public void fault(String path, Fault fault) {
		faults.put(path, fault);
	}

	/** Hace algo, una vez, justo antes de atender el pedido, que después sigue como siempre: otro que escribe en el medio. */
	public void before(String path, Runnable action) {
		actions.put(path, action);
	}

	/** A dónde redirige cada descarga, en lugar de a este servidor. {@code {token}} se cambia por uno de descarga. */
	public void redirectDownloadsTo(String location) {
		downloadLocation = location;
	}

	/** Los tokens siguientes dicen que vencen a esa hora, sirvan hasta cuando sirvan. {@code null} vuelve a lo normal. */
	public void announcingExpiry(Instant expiresAt) {
		announcedExpiry = expiresAt;
	}

	/** Los árboles siguientes vienen incompletos, como los de un repositorio demasiado grande: {@code truncated}. */
	public void truncatingTrees() {
		truncatedTrees = true;
	}

	/** Saca las fallas, las acciones, la redirección y lo anterior. */
	public void heal() {
		faults.clear();
		actions.clear();
		downloadLocation = null;
		announcedExpiry = null;
		truncatedTrees = false;
		withoutMembersPermission = false;
	}

	/** La App sin el permiso de organización {@code members: read}: GitHub contesta 403 al preguntar por un miembro. */
	public void withoutMembersPermission() {
		withoutMembersPermission = true;
	}

	/** Los tokens emitidos dejan de servir, aunque no hayan vencido. */
	public void revokeTokens() {
		tokens.clear();
	}

	// --- Lo que mira un test ---

	/** Todo lo que se emitió o se configuró y no tiene que aparecer en ningún lado. */
	public List<String> secrets() {
		return List.copyOf(secrets);
	}

	/** Suma un valor a {@link #secrets()} y lo devuelve. */
	public String secret(String value) {
		secrets.add(value);
		return value;
	}

	public List<TokenRequest> tokenRequests() {
		return List.copyOf(tokenRequests);
	}

	public List<Request> requests() {
		return List.copyOf(requests);
	}

	public List<Request> requestsTo(String path) {
		return requests.stream().filter(request -> request.path().contains(path)).toList();
	}

	public synchronized boolean hasRepository(String fullName) {
		return repositories.containsKey(fullName.toLowerCase(Locale.ROOT));
	}

	/** El commit en la punta de la rama. */
	public synchronized Commit head(String fullName, String branch) {
		Repository repository = repository(fullName);
		String sha = repository.branches.get(branch);
		StoredCommit commit = repository.commits.get(sha);
		Map<String, byte[]> files = new TreeMap<>();
		repository.trees.get(commit.tree()).forEach((path, entry) -> files.put(path, repository.blobs.get(entry.sha())));
		JsonNode request = commit.request();
		return new Commit(sha, commit.parents(), request.path("message").asString(),
				request.path("author").path("name").asString(), request.path("author").path("email").asString(),
				request.path("committer").path("name").asString(), request.path("committer").path("email").asString(), files);
	}

	public synchronized String mode(String fullName, String branch, String path) {
		Repository repository = repository(fullName);
		return repository.trees.get(repository.commits.get(repository.branches.get(branch)).tree()).get(path).mode();
	}

	// --- El servidor ---

	private void handle(HttpExchange exchange) throws IOException {
		String path = exchange.getRequestURI().toString();
		requests.add(new Request(exchange.getRequestMethod(), path, exchange.getRequestHeaders().getFirst("Authorization")));
		try (exchange) {
			Fault fault = faults.entrySet().stream().filter(entry -> path.contains(entry.getKey()))
					.map(Map.Entry::getValue).findFirst().orElse(null);
			if (fault != null) {
				fault.handle(exchange);
				return;
			}
			actions.keySet().stream().filter(path::contains).findFirst().map(actions::remove).ifPresent(Runnable::run);
			byte[] body = exchange.getRequestBody().readAllBytes();
			try {
				synchronized (this) {
					route(exchange, exchange.getRequestMethod(), exchange.getRequestURI().getPath(), body);
				}
			} catch (Refused e) {
				answer(exchange, e.status, "{\"message\": \"Rechazado\"}".getBytes(StandardCharsets.UTF_8));
			}
		}
	}

	private void route(HttpExchange exchange, String method, String path, byte[] body) throws IOException {
		String[] parts = path.substring(1).split("/");
		if (path.equals("/login/oauth/access_token") && method.equals("POST")) {
			exchangeCode(exchange, new String(body, StandardCharsets.UTF_8));
		} else if (parts[0].equals("app") && parts.length >= 3 && parts[1].equals("installations")) {
			requireApp(exchange);
			installationEndpoint(exchange, method, Long.parseLong(parts[2]), parts.length == 4, body);
		} else if (path.equals("/user/installations")) {
			listInstallations(exchange);
		} else if (path.startsWith("/user/memberships/orgs/") && parts.length == 4) {
			membership(exchange, parts[3]);
		} else if (parts[0].equals("orgs") && parts.length == 3 && parts[2].equals("repos") && method.equals("POST")) {
			createRepository(exchange, parts[1], JSON.readTree(body));
		} else if (parts[0].equals("repos") && parts.length >= 3) {
			String rest = Arrays.stream(parts).skip(3).collect(Collectors.joining("/"));
			repositoryEndpoint(exchange, method, parts[1], parts[2], rest, body);
		} else if (parts[0].equals("codeload") && parts.length == 4) {
			Repository repository = repository(parts[1] + "/" + parts[2]);
			answer(exchange, 200, tarGz(repository, parts[2] + "-" + parts[3], parts[3]));
		} else {
			throw new Refused(404);
		}
	}

	private void exchangeCode(HttpExchange exchange, String form) throws IOException {
		Map<String, String> fields = Arrays.stream(form.split("&")).map(field -> field.split("=", 2))
				.collect(Collectors.toMap(field -> field[0], field -> URLDecoder.decode(field[1], StandardCharsets.UTF_8)));
		if (!CLIENT_ID.equals(fields.get("client_id")) || !clientSecret.equals(fields.get("client_secret"))) {
			json(exchange, 200, Map.of("error", "incorrect_client_credentials"));
			return;
		}
		User user = codes.remove(fields.get("code"));
		if (user == null) {
			json(exchange, 200, Map.of("error", "bad_verification_code", "error_description", "The code is incorrect."));
			return;
		}
		String token = secret("ghu_" + random());
		userTokens.put(token, user);
		json(exchange, 200, Map.of("access_token", token, "token_type", "bearer", "scope", ""));
	}

	private void listInstallations(HttpExchange exchange) throws IOException {
		List<Long> visible = user(exchange).installations();
		Map<String, String> query = Arrays.stream(exchange.getRequestURI().getQuery().split("&"))
				.map(field -> field.split("=", 2)).collect(Collectors.toMap(field -> field[0], field -> field[1]));
		int size = Integer.parseInt(query.get("per_page"));
		int page = Integer.parseInt(query.get("page"));
		json(exchange, 200, Map.of("total_count", visible.size(), "installations", visible.stream()
				.skip((long) (page - 1) * size).limit(size).map(id -> Map.of("id", id)).toList()));
	}

	private User user(HttpExchange exchange) {
		User user = userTokens.get(bearer(exchange));
		if (user == null) {
			throw new Refused(401);
		}
		return user;
	}

	private void membership(HttpExchange exchange, String organization) throws IOException {
		User user = user(exchange);
		if (withoutMembersPermission) {
			throw new Refused(403);
		}
		String role = found(user.roles().get(organization));
		boolean pending = role.startsWith("pending:");
		long accountId = installations.values().stream().filter(found -> found.login().equals(organization))
				.map(Installation::accountId).findFirst().orElse(accountId(organization));
		json(exchange, 200, Map.of("state", pending ? "pending" : "active",
				"role", pending ? role.substring("pending:".length()) : role,
				"organization", Map.of("login", organization, "id", accountId)));
	}

	private void installationEndpoint(HttpExchange exchange, String method, long id, boolean tokenRequested, byte[] body)
			throws IOException {
		Installation installation = installations.get(id);
		if (installation == null) {
			throw new Refused(404);
		}
		if (!tokenRequested) {
			Map<String, Object> found = new LinkedHashMap<>();
			found.put("id", id);
			found.put("target_type", installation.type());
			found.put("account", Map.of("login", installation.login(), "type", installation.type(),
					"id", installation.accountId()));
			found.put("suspended_at", installation.suspended() ? clock.instant().toString() : null);
			json(exchange, 200, found);
			return;
		}
		if (!method.equals("POST")) {
			throw new Refused(404);
		}
		JsonNode request = JSON.readTree(body);
		List<String> names = request.path("repositories").valueStream().map(JsonNode::asString).toList();
		Map<String, String> permissions = new TreeMap<>();
		request.path("permissions").forEachEntry((name, level) -> permissions.put(name, level.asString()));
		tokenRequests.add(new TokenRequest(id, names, permissions));
		if (!names.stream().allMatch(name -> hasRepository(installation.login() + "/" + name))) {
			throw new Refused(422);
		}
		String token = secret("ghs_" + random());
		Instant expiresAt = clock.instant().plus(TOKEN_LIFETIME);
		tokens.put(token, new Issued(id, names, permissions, expiresAt));
		Instant announced = announcedExpiry == null ? expiresAt : announcedExpiry;
		json(exchange, 201, Map.of("token", token, "expires_at", announced.toString(), "permissions", permissions));
	}

	private void createRepository(HttpExchange exchange, String owner, JsonNode request) throws IOException {
		Issued token = issued(exchange, owner);
		if (!"write".equals(token.permissions().get("administration"))) {
			throw new Refused(403);
		}
		String fullName = owner + "/" + request.path("name").asString();
		if (hasRepository(fullName)) {
			throw new Refused(422);
		}
		String visibility = request.path("private").asBoolean() ? "private" : "public";
		repository(fullName, visibility, false);
		if (request.path("auto_init").asBoolean()) {
			commit(fullName, "main", Map.of("README.md", "# " + request.path("name").asString()));
		}
		json(exchange, 201, describe(fullName));
	}

	private Map<String, Object> describe(String fullName) {
		Repository repository = repository(fullName);
		return Map.of("full_name", fullName, "private", !repository.visibility.equals("public"),
				"visibility", repository.visibility, "is_template", repository.template);
	}

	private void repositoryEndpoint(HttpExchange exchange, String method, String owner, String name, String rest,
			byte[] body) throws IOException {
		Issued token = issued(exchange, owner);
		String fullName = owner + "/" + name;
		String contents = token.permissions().getOrDefault("contents", "");
		if (!hasRepository(fullName) || (!token.repositories().isEmpty() && !token.repositories().contains(name))) {
			throw new Refused(404);
		}
		// Los metadatos se leen con cualquier permiso.
		if (method.equals("GET") ? contents.isEmpty() && !rest.isEmpty() : !contents.equals("write")) {
			throw new Refused(403);
		}
		Repository repository = repository(fullName);
		if (rest.startsWith("git/") && repository.commits.isEmpty()) {
			throw new Refused(409);
		}
		String last = rest.substring(rest.lastIndexOf('/') + 1);
		switch (method + " " + rest.substring(0, rest.length() - last.length())) {
			case "GET " -> json(exchange, 200, describe(fullName));
			case "GET git/ref/heads/" -> reference(exchange, 200, last, found(repository.branches.get(last)));
			case "GET git/commits/" -> json(exchange, 200, Map.of("sha", last, "tree",
					Map.of("sha", found(repository.commits.get(last)).tree())));
			case "GET git/trees/" -> tree(exchange, repository, last);
			case "GET git/blobs/" -> answer(exchange, 200, found(repository.blobs.get(last)));
			case "GET tarball/" -> redirect(exchange, owner, name, last);
			case "POST git/" -> create(exchange, repository, last, JSON.readTree(body));
			case "PATCH git/refs/heads/" -> move(exchange, repository, last, JSON.readTree(body));
			default -> throw new Refused(404);
		}
	}

	private void tree(HttpExchange exchange, Repository repository, String sha) throws IOException {
		StoredCommit commit = repository.commits.get(sha);
		TreeMap<String, Entry> tree = found(repository.trees.get(commit == null ? sha : commit.tree()));
		List<Map<String, Object>> entries = new ArrayList<>();
		tree.keySet().stream().filter(path -> path.contains("/")).map(path -> path.substring(0, path.lastIndexOf('/')))
				.distinct().forEach(folder -> entries.add(Map.of("path", folder, "mode", "040000", "type", "tree",
						"sha", gitSha("tree", folder.getBytes(StandardCharsets.UTF_8)))));
		tree.forEach((path, entry) -> entries.add(Map.of("path", path, "mode", entry.mode(), "type", "blob",
				"sha", entry.sha(), "size", repository.blobs.get(entry.sha()).length)));
		// Incompleto es que faltan entradas: acá, todas.
		json(exchange, 200, Map.of("sha", sha, "tree", truncatedTrees ? List.of() : entries, "truncated", truncatedTrees));
	}

	private void redirect(HttpExchange exchange, String owner, String name, String sha) throws IOException {
		String token = secret("dl_" + random());
		String location = downloadLocation == null
				? url() + "/codeload/" + owner + "/" + name + "/" + sha + "?token={token}" : downloadLocation;
		exchange.getResponseHeaders().add("Location", location.replace("{token}", token));
		exchange.sendResponseHeaders(302, -1);
	}

	private void create(HttpExchange exchange, Repository repository, String kind, JsonNode request) throws IOException {
		switch (kind) {
			case "blobs" -> json(exchange, 201, Map.of("sha",
					storeBlob(repository, Base64.getDecoder().decode(request.path("content").asString()))));
			case "trees" -> {
				TreeMap<String, Entry> tree = new TreeMap<>();
				if (request.has("base_tree")) {
					tree.putAll(found(repository.trees.get(request.path("base_tree").asString())));
				}
				for (JsonNode entry : request.path("tree")) {
					String path = entry.path("path").asString();
					boolean removes = entry.has("sha") && entry.path("sha").isNull();
					// GitHub no acepta borrar lo que no está ni nombrar un archivo que no subieron.
					if (removes ? tree.remove(path) == null : !repository.blobs.containsKey(entry.path("sha").asString())) {
						throw new Refused(422);
					}
					if (!removes) {
						tree.put(path, new Entry(entry.path("mode").asString(), entry.path("sha").asString()));
					}
				}
				if (request.path("tree").isEmpty()) {
					throw new Refused(422);
				}
				// Una ruta no es a la vez archivo y carpeta.
				if (tree.keySet().stream().anyMatch(path -> tree.keySet().stream()
						.anyMatch(other -> other.startsWith(path + "/")))) {
					throw new Refused(422);
				}
				json(exchange, 201, Map.of("sha", storeTree(repository, tree)));
			}
			case "commits" -> {
				List<String> parents = request.path("parents").valueStream().map(JsonNode::asString).toList();
				if (!repository.trees.containsKey(request.path("tree").asString())
						|| !repository.commits.keySet().containsAll(parents)) {
					throw new Refused(422);
				}
				json(exchange, 201, Map.of("sha",
						storeCommit(repository, request.path("tree").asString(), parents, request)));
			}
			case "refs" -> {
				String branch = request.path("ref").asString().substring("refs/heads/".length());
				if (repository.branches.putIfAbsent(branch, request.path("sha").asString()) != null) {
					throw new Refused(422);
				}
				reference(exchange, 201, branch, repository.branches.get(branch));
			}
			default -> throw new Refused(404);
		}
	}

	private void move(HttpExchange exchange, Repository repository, String branch, JsonNode request) throws IOException {
		String target = request.path("sha").asString();
		String current = repository.branches.get(branch);
		if (current == null || !repository.commits.containsKey(target)
				|| (!request.path("force").asBoolean() && !descends(repository, target, current))) {
			throw new Refused(422);
		}
		repository.branches.put(branch, target);
		reference(exchange, 200, branch, target);
	}

	private static boolean descends(Repository repository, String commit, String ancestor) {
		return commit.equals(ancestor) || repository.commits.get(commit).parents().stream()
				.anyMatch(parent -> descends(repository, parent, ancestor));
	}

	private void reference(HttpExchange exchange, int status, String branch, String sha) throws IOException {
		json(exchange, status, Map.of("ref", "refs/heads/" + branch, "object", Map.of("type", "commit", "sha", sha)));
	}

	/** El token de instalación del pedido, si sirve para esa cuenta. */
	private Issued issued(HttpExchange exchange, String owner) {
		Issued token = tokens.get(bearer(exchange));
		if (token == null || !clock.instant().isBefore(token.expiresAt())) {
			throw new Refused(401);
		}
		if (!installations.get(token.installationId()).login().equalsIgnoreCase(owner)) {
			throw new Refused(404);
		}
		return token;
	}

	/** El JWT de la App: firmado con su clave, vigente y con no más de 10 minutos por delante. */
	private void requireApp(HttpExchange exchange) {
		String jwt = secret(bearer(exchange));
		String[] parts = jwt.split("\\.");
		try {
			Signature signature = Signature.getInstance("SHA256withRSA");
			signature.initVerify(APP_KEY.getPublic());
			signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
			JsonNode claims = JSON.readTree(Base64.getUrlDecoder().decode(parts[1]));
			long now = clock.instant().getEpochSecond();
			if (!signature.verify(Base64.getUrlDecoder().decode(parts[2]))
					|| !claims.path("iss").asString().equals(APP_ID) || claims.path("iat").asLong() > now
					|| claims.path("exp").asLong() <= now || claims.path("exp").asLong() > now + 600) {
				throw new Refused(401);
			}
		} catch (GeneralSecurityException | IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
			throw new Refused(401);
		}
	}

	private static String bearer(HttpExchange exchange) {
		String header = exchange.getRequestHeaders().getFirst("Authorization");
		if (header == null || !header.startsWith("Bearer ")) {
			throw new Refused(401);
		}
		return header.substring("Bearer ".length());
	}

	private Repository repository(String fullName) {
		return found(repositories.get(fullName.toLowerCase(Locale.ROOT)));
	}

	private static <T> T found(T value) {
		if (value == null) {
			throw new Refused(404);
		}
		return value;
	}

	private static String storeBlob(Repository repository, byte[] content) {
		String sha = gitSha("blob", content);
		repository.blobs.put(sha, content);
		return sha;
	}

	private static String storeTree(Repository repository, TreeMap<String, Entry> tree) {
		String sha = gitSha("tree", tree.toString().getBytes(StandardCharsets.UTF_8));
		repository.trees.put(sha, tree);
		return sha;
	}

	private static String storeCommit(Repository repository, String tree, List<String> parents, JsonNode request) {
		String sha = gitSha("commit", (tree + parents + request + repository.commits.size()).getBytes(StandardCharsets.UTF_8));
		repository.commits.put(sha, new StoredCommit(tree, parents, request));
		return sha;
	}

	private static String gitSha(String kind, byte[] content) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-1");
			digest.update((kind + " " + content.length + "\0").getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest.digest(content));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Un tar con una carpeta raíz, comprimido, como el de GitHub. */
	private static byte[] tarGz(Repository repository, String root, String commitSha) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (GZIPOutputStream tar = new GZIPOutputStream(bytes)) {
			for (Map.Entry<String, Entry> file : repository.trees.get(found(repository.commits.get(commitSha)).tree()).entrySet()) {
				byte[] content = repository.blobs.get(file.getValue().sha());
				tar.write(tarHeader(root + "/" + file.getKey(), content.length));
				tar.write(content);
				tar.write(new byte[(512 - content.length % 512) % 512]);
			}
			tar.write(new byte[1024]);
		}
		return bytes.toByteArray();
	}

	private static byte[] tarHeader(String name, int size) {
		byte[] header = new byte[512];
		put(header, 0, name);
		put(header, 100, "0000644\0");
		put(header, 108, "0000000\0");
		put(header, 116, "0000000\0");
		put(header, 124, String.format("%011o\0", size));
		put(header, 136, "00000000000\0");
		put(header, 148, "        ");
		put(header, 156, "0");
		put(header, 257, "ustar\00000");
		int sum = 0;
		for (byte b : header) {
			sum += b & 0xff;
		}
		put(header, 148, String.format("%06o\0 ", sum));
		return header;
	}

	private static void put(byte[] header, int offset, String text) {
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		System.arraycopy(bytes, 0, header, offset, bytes.length);
	}

	private void untilClosed() {
		try {
			closed.await(30, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static void json(HttpExchange exchange, int status, Map<String, ?> body) throws IOException {
		answer(exchange, status, JSON.writeValueAsBytes(body));
	}

	private static void answer(HttpExchange exchange, int status, byte[] body) throws IOException {
		exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
		if (body.length > 0) {
			exchange.getResponseBody().write(body);
		}
	}

	private static String random() {
		return UUID.randomUUID().toString().replace("-", "");
	}

	private static KeyPair generateKey() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			return generator.generateKeyPair();
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}
