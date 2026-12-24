package com.aulaquest.identity.domain;

import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.TenantId;

/** Una persona dentro de una organización. La misma persona en dos organizaciones son dos cuentas. */
@Entity
@Table(name = "identity_account")
public class Account {

	private static final int MAX_NAME = 100;
	private static final int MAX_EMAIL = 255;
	/**
	 * Lo único que puede tener el correo de una cuenta nueva: antes de la {@code @}, letras sin acento o acentuadas del
	 * alfabeto latino de un byte ({@code ñ}, {@code é}), números y {@code _%+'-}, en partes separadas por puntos; una
	 * sola {@code @}; y un dominio de etiquetas con letras sin acento, números y guiones.
	 */
	private static final Pattern EMAIL = Pattern.compile("[a-zà-öø-ÿ0-9_%+'-]+(?:\\.[a-zà-öø-ÿ0-9_%+'-]+)*"
			+ "@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)*");

	/** Letras y marcas que no se ven (rellenos de hangul, selectores de variante y parecidos): no entran. */
	static final String INVISIBLE = "\\u034F\\u115F\\u1160\\u17B4\\u17B5\\u180B-\\u180F\\u3164"
			+ "\\uFE00-\\uFE0F\\uFFA0\\x{E0100}-\\x{E01EF}";
	private static final String INITIAL = "[\\p{L}&&[^" + INVISIBLE + "]][\\p{M}&&[^" + INVISIBLE + "]]*";
	/**
	 * Una palabra de un nombre o de un apellido, por lo que puede tener: letras y marcas de cualquier alfabeto,
	 * números, apóstrofos, guiones y el punto medio. El punto va solo al final de la palabra o entre iniciales de
	 * una letra ({@code J.R.R.}, {@code J.-P.}): así no se puede escribir una dirección que el correo vuelva enlace.
	 */
	private static final Pattern NAME_WORD = Pattern.compile(
			"[[\\p{L}\\p{M}0-9'’‘´ʼ‐·・׳-]&&[^" + INVISIBLE + "]]+\\.?"
					+ "|" + INITIAL + "(?:\\.-?" + INITIAL + ")*\\.?");

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Version
	private Integer version;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(nullable = false)
	private String email;

	@Column(name = "first_names", nullable = false)
	private String firstNames;

	@Column(name = "last_names", nullable = false)
	private String lastNames;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Role role;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private AccountStatus status;

	@Column(name = "password_hash", nullable = false)
	private String passwordHash;

	@Column(name = "must_change_password", nullable = false)
	private boolean mustChangePassword;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "deactivated_at")
	private Instant deactivatedAt;

	protected Account() {
	}

	/** La organización no se pasa: es la del hilo, y la pone Hibernate al guardar. */
	public Account(String email, String firstNames, String lastNames, Role role, AccountStatus status,
			String passwordHash, boolean mustChangePassword, Instant now) {
		this.email = normalizeEmail(email);
		this.firstNames = requireName(firstNames, "Los nombres");
		this.lastNames = requireName(lastNames, "Los apellidos");
		this.role = role;
		this.status = status;
		this.passwordHash = passwordHash;
		this.mustChangePassword = mustChangePassword;
		this.createdAt = now;
	}

	/**
	 * El correo con el que se guarda una cuenta nueva: sin espacios alrededor, en minúsculas y solo con lo de la
	 * lista. Todo camino que crea una cuenta pasa por acá. Buscar no: una cuenta que ya existe se encuentra como está.
	 */
	public static String normalizeEmail(String email) {
		String normalized = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
		if (normalized.length() > MAX_EMAIL || !EMAIL.matcher(normalized).matches()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El email no es válido.");
		}
		return normalized;
	}

	/** Un dato con el que no se puede crear una cuenta: el nombre de su columna y un código fijo, sin copiar el valor. */
	public record FieldProblem(String field, String code) {
	}

	/**
	 * Lo que impediría invitar con estos datos, con las mismas reglas del alta. Solo mira los datos: no dice si el
	 * correo ya tiene cuenta.
	 *
	 * @param domains los permitidos de la organización ({@code PAR-26})
	 * @return vacía si la cuenta se podría crear
	 */
	public static List<FieldProblem> problemsWith(String email, String firstNames, String lastNames, List<?> domains) {
		List<FieldProblem> problems = new ArrayList<>();
		try {
			if (!InvitationPolicy.isAllowedDomain(domains, normalizeEmail(email))) {
				problems.add(new FieldProblem("email", "domain_not_allowed"));
			}
		} catch (ProblemException invalid) {
			problems.add(new FieldProblem("email", "invalid_email"));
		}
		addNameProblem(problems, "first_names", firstNames);
		addNameProblem(problems, "last_names", lastNames);
		return List.copyOf(problems);
	}

	private static void addNameProblem(List<FieldProblem> problems, String field, String value) {
		try {
			requireName(value, field);
		} catch (ProblemException invalid) {
			problems.add(new FieldProblem(field, "invalid_name"));
		}
	}

	public void activate() {
		become(role == Role.STUDENT && status == AccountStatus.PENDING_EMAIL
				? AccountStatus.PENDING_COURSE : AccountStatus.ACTIVE);
	}

	/**
	 * El alumno quedó validado en un curso: solo mueve de {@code PENDING_COURSE} a {@code ACTIVE}; lo demás queda como
	 * está ({@code PLAN.md} §11 n.º 350).
	 */
	public void completeCourseValidation() {
		if (role == Role.STUDENT && status == AccountStatus.PENDING_COURSE) {
			become(AccountStatus.ACTIVE);
		}
	}

	public void suspend() {
		become(AccountStatus.SUSPENDED);
	}

	/** Solo vuelve una suspendida: activar una pendiente es otra cosa. */
	public void reactivate() {
		if (status != AccountStatus.SUSPENDED) {
			throw new ProblemException(ProblemType.CONFLICT, "La cuenta no está suspendida.");
		}
		become(AccountStatus.ACTIVE);
	}

	/**
	 * Solo una cuenta activada y viva. Un alumno sin curso que deja de ser alumno ya no espera ninguno: queda activa.
	 */
	public void changeRole(Role next) {
		if (status == AccountStatus.PENDING_EMAIL || status == AccountStatus.DEACTIVATED) {
			throw new ProblemException(ProblemType.CONFLICT,
					"El rol se cambia en una cuenta activada y sin dar de baja.");
		}
		this.role = next;
		if (status == AccountStatus.PENDING_COURSE) {
			become(AccountStatus.ACTIVE);
		}
	}

	public void deactivate(Instant now) {
		become(AccountStatus.DEACTIVATED);
		this.deactivatedAt = now;
	}

	/** Con una clave elegida por la persona se termina la obligación de cambiar la inicial. */
	public void changePassword(String newPasswordHash) {
		this.passwordHash = newPasswordHash;
		this.mustChangePassword = false;
	}

	/** El administrador que perdió su correo elige otro, junto con su clave. */
	public void recoverAccess(String newEmail, String newPasswordHash) {
		this.email = normalizeEmail(newEmail);
		changePassword(newPasswordHash);
	}

	/**
	 * La persona corrige su nombre. Se guarda compuesto (NFC) y con un solo espacio entre palabras, y pasa por la misma
	 * lista y el mismo tope que el de una cuenta nueva, medido ya normalizado.
	 */
	public void rename(String newFirstNames, String newLastNames) {
		String first = requireName(tidy(newFirstNames), "Los nombres");
		this.lastNames = requireName(tidy(newLastNames), "Los apellidos");
		this.firstNames = first;
	}

	private static String tidy(String name) {
		return name == null ? null : Normalizer.normalize(name, Normalizer.Form.NFC).strip().replaceAll(" {2,}", " ");
	}

	private void become(AccountStatus next) {
		if (!status.canBecome(next)) {
			throw new ProblemException(ProblemType.CONFLICT, "La cuenta no puede pasar de " + status + " a " + next + ".");
		}
		this.status = next;
	}

	private static String requireName(String value, String what) {
		String name = value == null ? "" : value.strip();
		// El espacio común es lo único que separa palabras: cualquier otro hace fallar la palabra que lo trae.
		if (name.isEmpty() || name.length() > MAX_NAME || !Arrays.stream(name.split(" +"))
				.allMatch(word -> NAME_WORD.matcher(word).matches())) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, what + " son obligatorios, llevan hasta "
					+ MAX_NAME + " caracteres y solo letras, números, espacios, apóstrofos, guiones y puntos de "
					+ "abreviatura.");
		}
		return name;
	}

	public UUID id() {
		return id;
	}

	public UUID organizationId() {
		return organizationId;
	}

	public String email() {
		return email;
	}

	public String firstNames() {
		return firstNames;
	}

	public String lastNames() {
		return lastNames;
	}

	public Role role() {
		return role;
	}

	public AccountStatus status() {
		return status;
	}

	public String passwordHash() {
		return passwordHash;
	}

	public boolean mustChangePassword() {
		return mustChangePassword;
	}
}
