package com.aulaquest.practical.domain.rules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

import com.aulaquest.grading.spi.GradingProfile;

/**
 * Para qué versión del contenido corrió una prueba de la solución: vale si coincide con la vigente. Al publicar no
 * cambia, porque se congelan los commits verificados.
 *
 * @param mainSha  el commit de {@code main} verificado
 * @param testsSha el de {@code tests}, que trae las pruebas y la solución
 * @param planHash el de {@link #planHash}
 */
public record ContentVersion(String mainSha, String testsSha, String planHash) {

	public ContentVersion {
		Objects.requireNonNull(mainSha);
		Objects.requireNonNull(testsSha);
		Objects.requireNonNull(planHash);
	}

	/**
	 * SHA-256 de la plantilla, el perfil, el tiempo, la memoria y el plan de una entrega (que trae suites, selectores,
	 * tiempos y puntos). Cada campo va con su largo adelante, para que dos contenidos distintos no den los mismos bytes.
	 */
	public static String planHash(String templateOwner, String templateName, GradingProfile profile,
			Integer timeoutSeconds, Integer memoryMb, List<PlanSuite> suites) {
		MessageDigest digest;
		try {
			digest = MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("La JVM no tiene SHA-256.", e);
		}
		for (String field : new String[] {templateOwner, templateName, profile.key(), String.valueOf(timeoutSeconds),
				String.valueOf(memoryMb), RunPlan.json(suites)}) {
			byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
			digest.update((bytes.length + ":").getBytes(StandardCharsets.UTF_8));
			digest.update(bytes);
		}
		return HexFormat.of().formatHex(digest.digest());
	}
}
