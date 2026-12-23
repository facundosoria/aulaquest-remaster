package com.aulaquest.identity.domain;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Una institución. Es el dueño de casi todos los datos: cada cuenta, curso o moneda es de una sola. */
@Entity
@GlobalEntity("Es la organización misma.")
@Table(name = "identity_organization")
public class Organization {

	/** El nombre corto va en la dirección de entrada de la organización y no cambia nunca. */
	private static final Pattern SLUG = Pattern.compile("^[a-z0-9][a-z0-9-]{2,39}$");
	private static final int MAX_NAME = 160;
	/**
	 * Lo único que puede tener el nombre, que va en el cuerpo de los correos: letras y marcas de cualquier alfabeto
	 * (no las invisibles), números 0 a 9, el espacio común y estos signos. Los dos puntos, solo antes de un espacio o
	 * al final ({@code http://} no entra); sin {@code @} y sin saltos de línea.
	 */
	private static final Pattern NAME = Pattern.compile("(?:[[\\p{L}\\p{M}0-9 .,;'’‘´ʼ\"“”«»\\-‐–—()&/°№·+]&&[^"
			+ Account.INVISIBLE + "]]|:(?= |$))+");
	/** Las partes del nombre donde puede haber un punto: lo demás las separa. */
	private static final Pattern NAME_PARTS = Pattern.compile("[^\\p{L}\\p{M}0-9.]+");
	/**
	 * Lo que puede ser cada parte: una palabra con o sin punto al final, iniciales de una letra ({@code U.T.N.},
	 * {@code N.º}), una inicial y un número ({@code N.12}), un ordinal ({@code 1.º}) o un punto suelto. Así no se
	 * arma un dominio ni una dirección IP, que un programa de correo vuelve enlace.
	 */
	private static final Pattern NAME_PART = Pattern.compile("[\\p{L}\\p{M}0-9]+\\.?"
			+ "|\\p{L}\\p{M}*(?:\\.\\p{L}\\p{M}*)*\\.?"
			+ "|\\p{L}\\p{M}*\\.[0-9]+\\.?"
			+ "|[0-9]+\\.[ºª]\\.?"
			+ "|\\.");

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Version
	private Integer version;

	@Column(nullable = false, updatable = false)
	private String slug;

	@Column(nullable = false)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private OrganizationStatus status;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	/** Nulo: lo que diga la instalación. Todavía no hay endpoint que lo cambie. */
	@Column(name = "email_second_factor")
	private Boolean emailSecondFactor;

	protected Organization() {
	}

	public Organization(String slug, String name, Instant now) {
		if (slug == null || !SLUG.matcher(slug).matches()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El nombre corto de la organización lleva de 3 a 40 "
					+ "caracteres: minúsculas, números y guiones, sin empezar con guion.");
		}
		this.slug = slug;
		this.name = requireName(name);
		this.status = OrganizationStatus.ACTIVE;
		this.createdAt = now;
	}

	private static String requireName(String value) {
		String name = value == null ? "" : value.strip();
		if (name.isEmpty() || name.length() > MAX_NAME) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El nombre de la organización es obligatorio y lleva hasta " + MAX_NAME + " caracteres.");
		}
		if (!NAME.matcher(name).matches() || !NAME_PARTS.splitAsStream(name)
				.allMatch(part -> part.isEmpty() || NAME_PART.matcher(part).matches())) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El nombre de la organización lleva letras, "
					+ "números, espacios y signos de puntuación comunes, sin @ ni direcciones; un punto va al final de "
					+ "una palabra o entre iniciales (N.º 4, U.T.N.). Si va pegado a lo que sigue, dejá un espacio "
					+ "después del punto (Nro. 4, Gral. San Martín, D.E. 15). No entran ¡ ! ¿ ? ni #.");
		}
		return name;
	}

	public void suspend() {
		this.status = OrganizationStatus.SUSPENDED;
	}

	public void activate() {
		this.status = OrganizationStatus.ACTIVE;
	}

	/** Si al entrar se pide el código por correo. La organización puede salirse de lo que dice la instalación. */
	public boolean requiresEmailSecondFactor(boolean installationDefault) {
		return emailSecondFactor != null ? emailSecondFactor : installationDefault;
	}

	public boolean isActive() {
		return status == OrganizationStatus.ACTIVE;
	}

	public UUID id() {
		return id;
	}

	public String slug() {
		return slug;
	}

	public String name() {
		return name;
	}

	public OrganizationStatus status() {
		return status;
	}
}
