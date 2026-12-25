package com.aulaquest.notifications.domain.rules;

import java.util.UUID;

/**
 * Las rutas del front a las que lleva un aviso, armadas solo con ids y de una lista cerrada ({@link LinkTarget}).
 * Ningún método recibe un texto: no hay forma de que una dirección que vino de afuera llegue a un aviso. Un id
 * siempre mide 36 caracteres, así que el enlace más largo (unos 110) entra en la columna de 300.
 *
 * <p>El intento, la publicación y la moderación siguen las rutas del front del sistema viejo
 * ({@code frontend/app/src/app/features/challenges/attempts.routes.ts:36},
 * {@code features/community/community.routes.ts:39} y {@code :50}, bajo {@code /courses/:cohortId/community}:
 * {@code features/courses/courses.routes.ts:127}). El desafío y la cuenta de monedas son rutas nuevas: el viejo
 * mandaba {@code /comisiones/{id}/desafios/{id}}
 * ({@code services/notifications/.../notifications/service/ChallengePublishNotificationService.java:224}) y
 * {@code /accounting} sin cohorte ({@code authenticated-shell.routes.ts:189}). Las rutas definitivas las decide la
 * etapa del front: acá están todas en un solo lugar para cambiarlas sin tocar nada más.
 */
public final class NotificationLinks {

	public static final int MAX_LENGTH = 300;

	private NotificationLinks() {
	}

	public static String challenge(UUID cohortId, UUID challengeId) {
		return "/courses/" + required(cohortId, "cohorte") + "/challenges/" + required(challengeId, "desafío");
	}

	public static String attempt(UUID attemptId) {
		return "/attempts/" + required(attemptId, "intento") + "/review";
	}

	public static String coinsAccount(UUID cohortId) {
		return "/accounting/" + required(cohortId, "cohorte");
	}

	public static String post(UUID cohortId, UUID postId) {
		return "/courses/" + required(cohortId, "cohorte") + "/community/posts/" + required(postId, "publicación");
	}

	public static String reports(UUID cohortId) {
		return "/courses/" + required(cohortId, "cohorte") + "/community/moderation";
	}

	public static String terms() {
		return "/terms";
	}

	/**
	 * La ruta de ese destino. {@code cohortId} y {@code subjectId} son los ids que el destino pida: el intento
	 * solo el suyo; la cuenta y los reportes solo la cohorte; el desafío y la publicación los dos.
	 */
	public static String of(LinkTarget target, UUID cohortId, UUID subjectId) {
		return switch (target) {
			case CHALLENGE -> challenge(cohortId, subjectId);
			case ATTEMPT -> attempt(subjectId);
			case COINS_ACCOUNT -> coinsAccount(cohortId);
			case POST -> post(cohortId, subjectId);
			case REPORTS -> reports(cohortId);
			case TERMS -> terms();
		};
	}

	private static UUID required(UUID id, String what) {
		if (id == null) {
			throw new IllegalArgumentException("Al enlace le falta el id de " + what + ".");
		}
		return id;
	}
}
