package com.aulaquest.practical.infrastructure.github;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import com.aulaquest.practical.domain.port.GitHost;
import com.aulaquest.practical.domain.port.GitHostException;
import com.aulaquest.practical.domain.port.GitHostException.Reason;
import com.aulaquest.practical.domain.port.GitRepository;
import com.aulaquest.practical.domain.rules.GitNames;
import com.aulaquest.practical.domain.rules.SaveLimits;
import com.aulaquest.practical.infrastructure.github.GitHubHttp.Reply;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

/**
 * {@link GitHost} sobre el API REST de GitHub ({@code plan.md}, "GitHub"). Cada operación pide el token del permiso
 * mínimo para ese repositorio ({@link InstallationTokens}) y habla por {@link GitHubHttp}, que pone los topes y arma
 * los errores.
 *
 * <p>Un guardado son cinco pedidos y uno más por archivo (y otro si borra). GitHub vuelve a comprobar en el último, al
 * mover {@code main} sin forzar, que nadie escribió en el medio.
 */
final class GitHubGitHost implements GitHost {

	private static final Logger LOG = LoggerFactory.getLogger(GitHubGitHost.class);

	/** El árbol recursivo de GitHub llega hasta 7 MB; lo que pasa de ahí viene con {@code truncated}. */
	private static final int MAX_TREE_BYTES = 8 * 1024 * 1024;
	/**
	 * Un poco más que los 10 MiB sin comprimir que acepta {@code grading}: un {@code tar.gz} más grande que esto ya los
	 * pasó antes del corte, y es {@code grading} quien lo rechaza.
	 */
	static final int MAX_TARBALL_BYTES = 10 * 1024 * 1024 + 64 * 1024;
	/** El {@code code} de GitHub tiene 20 caracteres. */
	private static final int MAX_CODE = 512;
	private static final int PAGE_SIZE = 100;
	private static final int MAX_PAGES = 10;

	private static final String RAW_TYPE = "application/vnd.github.raw+json";
	private static final String FILE_MODE = "100644";
	private static final String EXECUTABLE_MODE = "100755";
	/** Autor y committer de todo commit. {@code .invalid} no es de nadie: GitHub no lo asocia a ninguna cuenta. */
	private static final Map<String, String> NEUTRAL_IDENTITY =
			Map.of("name", "AulaQuest", "email", "commits@aulaquest.invalid");
	private static final String MAIN_REF = "refs/heads/main";

	private final Optional<GitHubApp> app;
	private final URI webUrl;
	private final DownloadHosts downloadHosts;
	private final GitHubHttp http;
	private final InstallationTokens tokens;
	private final Clock clock;

	GitHubGitHost(GitHubSettings settings, Clock clock) {
		this.app = settings.app();
		this.webUrl = settings.webUrl();
		this.downloadHosts = settings.downloadHosts();
		this.http = new GitHubHttp(settings);
		this.tokens = app.map(configured -> new InstallationTokens(http, configured, clock)).orElse(null);
		this.clock = clock;
	}

	@Override
	public boolean isConfigured() {
		return app.isPresent();
	}

	@Override
	public URI installationUrl(String state) {
		return URI.create(webUrl + "/apps/" + app().slug() + "/installations/new?state=" + encoded(state));
	}

	@Override
	public boolean userCanSeeInstallation(String code, long installationId) {
		return userSeeing(code, installationId).isPresent();
	}

	@Override
	public Optional<AdministeredOrganization> administeredOrganization(String code, long installationId) {
		Optional<AdministeredOrganization> account = activeInstallation(installationId).flatMap(json -> json.read(body -> {
			JsonNode owner = GitHubHttp.required(body, "account");
			if (!GitHubHttp.text(owner, "type").equals("Organization")) {
				return Optional.empty();
			}
			String login = GitHubHttp.text(owner, "login");
			if (!GitNames.isAccount(login)) {
				throw new IllegalArgumentException("No es una cuenta.");
			}
			return Optional.of(new AdministeredOrganization(GitHubHttp.number(owner, "id"), login));
		}));
		if (account.isEmpty()) {
			return Optional.empty();
		}
		return userSeeing(code, installationId).filter(user -> administers(user, account.get()))
				.flatMap(user -> account);
	}

	/** La respuesta de una instalación que existe, es de la App y no está suspendida. */
	private Optional<Reply> activeInstallation(long installationId) {
		GitToken jwt = app().jwt(clock.instant());
		if (installationId <= 0) {
			return Optional.empty();
		}
		Reply reply = http.api("leer la instalación", "GET", "/app/installations/" + installationId, jwt, null);
		if (reply.status() == 404) {
			return Optional.empty();
		}
		reply.expect(200);
		return reply.read(json -> json.path("suspended_at").isMissingNode() || json.path("suspended_at").isNull())
				? Optional.of(reply) : Optional.empty();
	}

	/** El token de la persona del {@code code}, si ve esa instalación. Se usa en memoria y se descarta. */
	private Optional<GitToken> userSeeing(String code, long installationId) {
		GitHubApp configured = app();
		if (code == null || code.isBlank() || code.length() > MAX_CODE) {
			return Optional.empty();
		}
		return exchange(configured, code).filter(user -> sees(user, installationId));
	}

	/**
	 * Falla cerrado: 404 es que no es miembro, y 403 que GitHub no deja saberlo (sobre todo, la App sin el permiso
	 * {@code members: read}). Solo un {@code admin} activo administra.
	 */
	private boolean administers(GitToken user, AdministeredOrganization organization) {
		String operation = "comprobar quién administra la organización";
		Reply reply = http.api(operation, "GET", "/user/memberships/orgs/" + organization.login(), user, null);
		if (reply.status() == 403) {
			LOG.warn("GitHub, {}: respondió 403. La App necesita el permiso de organización members: read.", operation);
			return false;
		}
		if (reply.status() == 404) {
			return false;
		}
		return reply.expect(200).read(json -> GitHubHttp.text(json, "state").equals("active")
				&& GitHubHttp.text(json, "role").equals("admin")
				&& GitHubHttp.number(GitHubHttp.required(json, "organization"), "id") == organization.accountId());
	}

	/** Vacío si GitHub no acepta el {@code code}. Otro rechazo es de la App (su client secret) y es un error. */
	private Optional<GitToken> exchange(GitHubApp configured, String code) {
		String operation = "canjear el code";
		Reply reply = http.webForm(operation, "/login/oauth/access_token",
				"client_id=" + encoded(configured.clientId())
						+ "&client_secret=" + encoded(configured.clientSecret().reveal())
						+ "&code=" + encoded(code));
		if (reply.status() != 200) {
			throw GitHubHttp.unavailable(operation, "respondió algo que no se esperaba", reply.status());
		}
		String error = reply.read(json -> json.has("error") ? GitHubHttp.text(json, "error") : "");
		if (error.equals("bad_verification_code")) {
			return Optional.empty();
		}
		if (!error.isEmpty()) {
			throw GitHubHttp.unavailable(operation, "lo rechazó por algo que no es el code (revisar client-id y "
					+ "client-secret)", reply.status());
		}
		return Optional.of(reply.read(json -> GitToken.of(GitHubHttp.text(json, "access_token"))));
	}

	/** Mira hasta 1.000 instalaciones: más allá, es como si no la viera. */
	private boolean sees(GitToken user, long installationId) {
		for (int page = 1; page <= MAX_PAGES; page++) {
			Reply reply = http.api("listar las instalaciones de la persona", "GET",
					"/user/installations?per_page=" + PAGE_SIZE + "&page=" + page, user, null).expect(200);
			List<Long> ids = reply.read(json -> GitHubHttp.array(json, "installations").valueStream()
					.map(installation -> GitHubHttp.number(installation, "id")).toList());
			if (ids.contains(installationId)) {
				return true;
			}
			if (ids.size() < PAGE_SIZE) {
				return false;
			}
		}
		return false;
	}

	@Override
	public Optional<Installation> installation(long installationId) {
		return activeInstallation(installationId).map(reply -> reply.read(json -> {
			JsonNode account = GitHubHttp.required(json, "account");
			boolean organization = GitHubHttp.text(account, "type").equals("Organization");
			String login = GitHubHttp.text(account, "login");
			// El login de una organización se guarda y va en direcciones; el de un usuario solo se rechaza.
			if (organization && !GitNames.isAccount(login)) {
				throw new IllegalArgumentException("No es una cuenta.");
			}
			return new Installation(login, organization);
		}));
	}

	@Override
	public Optional<RepositoryInfo> repository(GitRepository repository) {
		try {
			return Optional.of(read(repository, "leer el repositorio", "").expect(200).read(json -> new RepositoryInfo(
					// "internal" también es private, pero lo ve toda la empresa.
					GitHubHttp.bool(json, "private") && GitHubHttp.text(json, "visibility").equals("private"),
					GitHubHttp.bool(json, "is_template"))));
		} catch (GitHostException e) {
			if (e.reason() == Reason.NOT_FOUND) {
				return Optional.empty();
			}
			throw e;
		}
	}

	@Override
	public Optional<String> branchHead(GitRepository repository, Branch branch) {
		String name = switch (branch) {
			case MAIN -> "main";
			case TESTS -> "tests";
		};
		return head(read(repository, "leer una rama", "/git/ref/heads/" + name));
	}

	/** El commit de una rama; vacío si no está o si el repositorio no tiene commits (409). */
	private static Optional<String> head(Reply reply) {
		if (reply.status() == 404 || reply.status() == 409) {
			return Optional.empty();
		}
		return Optional.of(reply.expect(200).read(json -> sha(GitHubHttp.required(json, "object"))));
	}

	@Override
	public Tree tree(GitRepository repository, String commitSha) {
		Reply reply = call(repository, tokens().toRead(repository), "leer el árbol", "GET",
				"/git/trees/" + checked(commitSha) + "?recursive=1", null, null, MAX_TREE_BYTES).expect(200);
		return reply.read(json -> new Tree(
				entries(json).filter(entry -> isRegularFile(GitHubHttp.text(entry, "mode")))
						.map(entry -> new TreeFile(GitHubHttp.text(entry, "path"), sha(entry),
								GitHubHttp.number(entry, "size"),
								GitHubHttp.text(entry, "mode").equals(EXECUTABLE_MODE)))
						.toList(),
				GitHubHttp.bool(json, "truncated")));
	}

	private static Stream<JsonNode> entries(JsonNode tree) {
		return GitHubHttp.array(tree, "tree").valueStream();
	}

	/** Ni carpetas, ni enlaces simbólicos, ni submódulos. */
	private static boolean isRegularFile(String mode) {
		return mode.equals(FILE_MODE) || mode.equals(EXECUTABLE_MODE);
	}

	/** Un archivo de más de 1 MiB, el tope de la spec, es {@code UNAVAILABLE}: antes se mira {@link TreeFile#size}. */
	@Override
	public byte[] blob(GitRepository repository, String blobSha) {
		return call(repository, tokens().toRead(repository), "leer un archivo", "GET",
				"/git/blobs/" + checked(blobSha), null, RAW_TYPE, SaveLimits.MAX_FILE_BYTES).expect(200).wholeBody();
	}

	/**
	 * Lo baja entero a memoria, con su tope y su tiempo. Si pasa del tope, el flujo da lo que entró y después falla con
	 * {@link IOException}: nunca parece un archivo completo.
	 */
	@Override
	public InputStream tarball(GitRepository repository, String commitSha) {
		String operation = "pedir una descarga";
		Reply redirect = read(repository, operation, "/tarball/" + checked(commitSha)).expect(302);
		URI target = redirect.location().flatMap(downloadHosts::allowed).orElseThrow(() -> GitHubHttp.unavailable(
				operation, "redirige a un lugar que no está en la lista", redirect.status()));
		Reply file = http.download("bajar una descarga", target, MAX_TARBALL_BYTES).expect(200);
		InputStream received = new ByteArrayInputStream(file.body());
		return file.truncated() ? new SequenceInputStream(received, new TooLarge()) : received;
	}

	@Override
	public boolean createPrivateRepository(GitRepository repository) {
		String operation = "crear un repositorio";
		GitToken token = tokens().toCreateRepositories(repository.installationId());
		// auto_init: GitHub no acepta archivos en un repositorio sin ningún commit. Lo pisa initialCommit.
		Reply reply = checkingToken(token, http.api(operation, "POST", "/orgs/" + repository.owner() + "/repos", token,
				Map.of("name", repository.name(), "private", true, "auto_init", true)));
		if (reply.status() == 422) {
			Optional<RepositoryInfo> existing = repository(repository);
			if (existing.isPresent()) {
				// Puede ser uno que se creó sin ser privado y falló: en ese no se escribe.
				if (!existing.get().isPrivate()) {
					throw GitHubHttp.unavailable(operation, "el que ya estaba no es privado", reply.status());
				}
				return false;
			}
		}
		if (reply.status() != 201) {
			throw GitHubHttp.unavailable(operation, "no lo creó", reply.status());
		}
		if (!reply.read(json -> GitHubHttp.bool(json, "private"))) {
			throw GitHubHttp.unavailable(operation, "no lo creó privado", reply.status());
		}
		return true;
	}

	@Override
	public String initialCommit(GitRepository repository, List<FileContent> files) {
		if (files.isEmpty()) {
			throw new IllegalArgumentException("El commit inicial lleva al menos un archivo.");
		}
		String tree = createTree(repository, null, writtenEntries(repository, files));
		String commit = createCommit(repository, "Código inicial", tree, List.of());
		boolean exists = head(write(repository, "leer main", "GET", "/git/ref/heads/main", null)).isPresent();
		Reply moved = exists
				? write(repository, "mover main", "PATCH", "/git/refs/heads/main", Map.of("sha", commit, "force", true))
						.expect(200)
				// La cuenta puede tener otra rama por defecto: entonces main todavía no está.
				: write(repository, "crear main", "POST", "/git/refs", Map.of("ref", MAIN_REF, "sha", commit)).expect(201);
		return moved.read(json -> sha(GitHubHttp.required(json, "object")));
	}

	@Override
	public String commit(GitRepository repository, String baseSha, List<FileContent> written, List<String> deleted) {
		String base = checked(baseSha);
		requireMainAt(repository, base);
		String baseTree = write(repository, "leer un commit", "GET", "/git/commits/" + base, null).expect(200)
				.read(json -> sha(GitHubHttp.required(json, "tree")));
		List<Map<String, Object>> entries = writtenEntries(repository, written);
		if (!deleted.isEmpty()) {
			// GitHub rechaza borrar lo que no está.
			Set<String> present = paths(repository, baseTree);
			deleted.stream().filter(present::contains).forEach(path -> entries.add(entry(path, FILE_MODE, null)));
		}
		String tree = entries.isEmpty() ? baseTree : createTree(repository, baseTree, entries);
		String commit = createCommit(repository, "Guardado desde AulaQuest", tree, List.of(base));
		Reply moved = write(repository, "mover main", "PATCH", "/git/refs/heads/main",
				Map.of("sha", commit, "force", false));
		if (moved.status() == 422 || moved.status() == 409) {
			// No es un avance de donde está main ahora. Si main sigue en la base, el rechazo es por otra cosa.
			requireMainAt(repository, base);
		}
		return moved.expect(200).read(json -> sha(GitHubHttp.required(json, "object")));
	}

	private void requireMainAt(GitRepository repository, String base) {
		if (!head(write(repository, "leer main", "GET", "/git/ref/heads/main", null)).equals(Optional.of(base))) {
			throw new GitHostException(Reason.CONFLICT, null);
		}
	}

	private Set<String> paths(GitRepository repository, String treeSha) {
		String operation = "leer el árbol";
		Reply reply = call(repository, tokens().toWrite(repository), operation, "GET",
				"/git/trees/" + treeSha + "?recursive=1", null, null, MAX_TREE_BYTES).expect(200);
		if (reply.read(json -> GitHubHttp.bool(json, "truncated"))) {
			throw GitHubHttp.unavailable(operation, "vino incompleto", reply.status());
		}
		return reply.read(json -> new HashSet<>(entries(json)
				.filter(entry -> !GitHubHttp.text(entry, "type").equals("tree"))
				.map(entry -> GitHubHttp.text(entry, "path")).toList()));
	}

	private List<Map<String, Object>> writtenEntries(GitRepository repository, List<FileContent> files) {
		List<Map<String, Object>> entries = new ArrayList<>();
		for (FileContent file : files) {
			String blob = createdSha(write(repository, "subir un archivo", "POST", "/git/blobs", Map.of(
					"content", Base64.getEncoder().encodeToString(file.content()), "encoding", "base64")));
			entries.add(entry(file.path(), file.executable() ? EXECUTABLE_MODE : FILE_MODE, blob));
		}
		return entries;
	}

	/** @param blobSha {@code null} borra la ruta: tiene que ir escrito en el JSON */
	private static Map<String, Object> entry(String path, String mode, String blobSha) {
		Map<String, Object> entry = new LinkedHashMap<>();
		entry.put("path", path);
		entry.put("mode", mode);
		entry.put("type", "blob");
		entry.put("sha", blobSha);
		return entry;
	}

	/** @param base el árbol sobre el que se aplica, o {@code null} para que tenga solo {@code entries} */
	private String createTree(GitRepository repository, String base, List<Map<String, Object>> entries) {
		return createdSha(write(repository, "crear un árbol", "POST", "/git/trees",
				base == null ? Map.of("tree", entries) : Map.of("base_tree", base, "tree", entries)));
	}

	private String createCommit(GitRepository repository, String message, String tree, List<String> parents) {
		return createdSha(write(repository, "crear un commit", "POST", "/git/commits", Map.of("message", message,
				"tree", tree, "parents", parents, "author", NEUTRAL_IDENTITY, "committer", NEUTRAL_IDENTITY)));
	}

	private Reply read(GitRepository repository, String operation, String path) {
		return call(repository, tokens().toRead(repository), operation, "GET", path, null, null,
				GitHubHttp.MAX_JSON_BYTES);
	}

	private Reply write(GitRepository repository, String operation, String method, String path, Object body) {
		return call(repository, tokens().toWrite(repository), operation, method, path, body, null,
				GitHubHttp.MAX_JSON_BYTES);
	}

	private Reply call(GitRepository repository, GitToken token, String operation, String method, String path,
			Object body, String accept, int maxBytes) {
		String target = "/repos/" + repository.owner() + "/" + repository.name() + path;
		return checkingToken(token, http.api(operation, method, target, token, body,
				accept == null ? GitHubHttp.JSON_TYPE : accept, maxBytes));
	}

	/** Un token que GitHub ya no acepta (por ejemplo, se reinstaló la App) no se vuelve a usar. */
	private Reply checkingToken(GitToken token, Reply reply) {
		if (reply.status() == 401) {
			tokens.forget(token);
		}
		return reply;
	}

	private GitHubApp app() {
		return app.orElseThrow(() -> new GitHostException(Reason.NOT_CONFIGURED, null));
	}

	private InstallationTokens tokens() {
		app();
		return tokens;
	}

	private static String createdSha(Reply reply) {
		return reply.expect(201).read(GitHubGitHost::sha);
	}

	private static String sha(JsonNode node) {
		return checked(GitHubHttp.text(node, "sha"));
	}

	/** Lo que va en una dirección como commit o archivo es siempre un id de Git entero. */
	private static String checked(String sha) {
		if (!GitNames.isCommitSha(sha)) {
			throw new IllegalArgumentException("No es un id de Git.");
		}
		return sha;
	}

	private static String encoded(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	/** Lo que sigue después del tope de una descarga: un error. */
	private static final class TooLarge extends InputStream {

		@Override
		public int read() throws IOException {
			throw new IOException("La descarga de GitHub es demasiado grande.");
		}

		@Override
		public int read(byte[] buffer, int offset, int length) throws IOException {
			throw new IOException("La descarga de GitHub es demasiado grande.");
		}
	}
}
