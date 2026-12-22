package com.aulaquest.practical.domain.port;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.List;
import java.util.Optional;

/**
 * El GitHub de la organización, visto desde el resto de {@code practical} ({@code plan.md}, "GitHub"). Recibe y
 * devuelve datos de repositorios, <b>nunca tokens</b>: qué token pide cada operación, para qué repositorio y con qué
 * permiso lo decide el adaptador.
 *
 * <p>Todas las operaciones llaman a GitHub (salvo {@link #isConfigured} e {@link #installationUrl}): se llaman
 * <b>fuera de cualquier transacción</b>. Cualquiera puede tirar {@link GitHostException}; sin la App configurada,
 * con {@code NOT_CONFIGURED}.
 */
public interface GitHost {

	/** Las ramas que {@code practical} lee de una plantilla y de un repositorio de alumno. */
	enum Branch {
		MAIN,
		TESTS
	}

	/** @param organization si la cuenta es una organización de GitHub y no un usuario */
	record Installation(String accountLogin, boolean organization) {
	}

	/** @param accountId el id numérico de la cuenta en GitHub, que no cambia con el nombre */
	record AdministeredOrganization(long accountId, String login) {
	}

	record RepositoryInfo(boolean isPrivate, boolean isTemplate) {
	}

	/** Un archivo regular de un commit. @param size en bytes */
	record TreeFile(String path, String blobSha, long size, boolean executable) {
	}

	/** @param truncated si GitHub no devolvió el árbol entero: entonces la lista está incompleta */
	record Tree(List<TreeFile> files, boolean truncated) {

		public Tree {
			files = List.copyOf(files);
		}
	}

	/** Un archivo que se escribe. */
	record FileContent(String path, byte[] content, boolean executable) {
	}

	/** Si la GitHub App de la instalación está configurada. No llama a GitHub. */
	boolean isConfigured();

	/** La URL donde el administrador instala la App, con el {@code state} del flujo. No llama a GitHub. */
	URI installationUrl(String state);

	/**
	 * Canjea el {@code code} del callback por un token de usuario, mira si la instalación está entre las que esa persona
	 * ve y descarta el token. Un {@code code} que GitHub no acepta es {@code false}.
	 */
	boolean userCanSeeInstallation(String code, long installationId);

	/**
	 * La organización de GitHub de la instalación, si la persona del {@code code} la <b>administra</b>: ve la
	 * instalación como en {@link #userCanSeeInstallation} y, con el mismo token (el {@code code} sirve una vez), es
	 * miembro activo con rol {@code admin} según {@code GET /user/memberships/orgs/{org}}, que además tiene que
	 * contestar por esa organización, comparada por id. La App necesita para eso el permiso de organización
	 * {@code members: read}; sin él GitHub contesta 403 y es vacío. También es vacío con una instalación suspendida
	 * o que no es de una organización.
	 */
	Optional<AdministeredOrganization> administeredOrganization(String code, long installationId);

	/** La instalación de la App; vacío si no existe, no es de esta App o está suspendida. */
	Optional<Installation> installation(long installationId);

	/** El repositorio; vacío si la instalación no lo ve. */
	Optional<RepositoryInfo> repository(GitRepository repository);

	/** El commit en la punta de la rama; vacío si la rama no existe. */
	Optional<String> branchHead(GitRepository repository, Branch branch);

	/** Los archivos regulares de un commit, con todos sus niveles. */
	Tree tree(GitRepository repository, String commitSha);

	/** El contenido de un archivo, por su id en el árbol. */
	byte[] blob(GitRepository repository, String blobSha);

	/**
	 * El {@code tarball} del commit como lo manda GitHub: un tar comprimido con gzip y con una carpeta raíz. Quien
	 * llama lo cierra.
	 */
	InputStream tarball(GitRepository repository, String commitSha) throws IOException;

	/**
	 * Crea el repositorio privado, sin colaboradores.
	 *
	 * @return {@code false} si ya había uno privado con ese nombre en la cuenta: no se toca
	 * @throws GitHostException {@code UNAVAILABLE} si el que ya había no es privado, o si GitHub lo crea sin serlo
	 */
	boolean createPrivateRepository(GitRepository repository);

	/**
	 * Deja {@code main} en un solo commit, sin padres, con exactamente esos archivos, firmado (autor y committer) por
	 * la identidad neutra de AulaQuest. Repetirlo vuelve a dejarlo así: es para un repositorio que el alumno todavía
	 * no usa.
	 *
	 * @return el commit
	 */
	String initialCommit(GitRepository repository, List<FileContent> files);

	/**
	 * Un commit sobre {@code baseSha} con los archivos escritos y los borrados, firmado por la identidad neutra, y mueve
	 * {@code main} sin forzar. Borrar una ruta que no está no es un error.
	 *
	 * @return el commit
	 * @throws GitHostException {@code CONFLICT} si {@code main} no está en {@code baseSha}; entonces no cambia
	 */
	String commit(GitRepository repository, String baseSha, List<FileContent> written, List<String> deleted);
}
