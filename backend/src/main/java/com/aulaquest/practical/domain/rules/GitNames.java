package com.aulaquest.practical.domain.rules;

/**
 * La forma de los nombres de Git que {@code practical} guarda y que el adaptador de GitHub pone en una URL: la cuenta,
 * el repositorio y el commit. Es la lista de lo permitido y el único lugar que la define ({@code AGENTS.md}, "Cómo se
 * trabaja" n.º 7): quien arma una URL con un nombre lo hace pasar antes por acá.
 *
 * <ul>
 *   <li>Cuenta: de 1 a 39 letras o dígitos ASCII o {@code -}, sin empezar ni terminar con {@code -}.</li>
 *   <li>Repositorio: de 1 a 100 caracteres de {@code [A-Za-z0-9._-]} (spec, "Contenido de un desafío práctico"), y
 *       nunca {@code .} ni {@code ..}, que en una URL son otra carpeta.</li>
 *   <li>Commit: 40 dígitos hexadecimales en minúscula, como los devuelve GitHub.</li>
 * </ul>
 */
public final class GitNames {

	public static final int MAX_ACCOUNT = 39;
	public static final int MAX_REPOSITORY = 100;
	public static final int SHA_LENGTH = 40;

	private GitNames() {
	}

	public static boolean isAccount(String login) {
		return login != null && !login.isEmpty() && login.length() <= MAX_ACCOUNT && Texts.onlyAscii(login, "-")
				&& login.charAt(0) != '-' && login.charAt(login.length() - 1) != '-';
	}

	public static boolean isRepository(String name) {
		return name != null && !name.isEmpty() && name.length() <= MAX_REPOSITORY && Texts.onlyAscii(name, "._-")
				&& !name.equals(".") && !name.equals("..");
	}

	public static boolean isCommitSha(String sha) {
		if (sha == null || sha.length() != SHA_LENGTH) {
			return false;
		}
		for (int i = 0; i < sha.length(); i++) {
			char c = sha.charAt(i);
			if ((c < '0' || c > '9') && (c < 'a' || c > 'f')) {
				return false;
			}
		}
		return true;
	}
}
