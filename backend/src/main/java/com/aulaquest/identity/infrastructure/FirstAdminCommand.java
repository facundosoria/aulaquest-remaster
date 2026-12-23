package com.aulaquest.identity.infrastructure;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

import com.aulaquest.identity.application.FirstAdminService;
import com.aulaquest.identity.application.FirstAdminService.FirstAdmin;
import com.aulaquest.identity.domain.OneTimeToken;
import com.aulaquest.platform.spi.error.ProblemException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;

/**
 * El comando del primer administrador: lee sus parámetros de la línea de comandos (y de ningún otro lado), llama al
 * servicio y escribe el resultado en {@code out}.
 * El enlace va solo ahí, nunca al log. No recibe ninguna clave: los argumentos de un proceso se ven en la lista de
 * procesos.
 */
public class FirstAdminCommand {

	public static final String PREFIX = "aulaquest.identity.first-admin.";

	private static final Logger log = LoggerFactory.getLogger(FirstAdminCommand.class);

	private final FirstAdminService service;

	public FirstAdminCommand(FirstAdminService service) {
		this.service = service;
	}

	/** @return el código de salida del proceso: 0 si quedó un administrador pendiente con su enlace */
	public int execute(ApplicationArguments arguments, PrintStream out) {
		List<String> missing = new ArrayList<>();
		List<String> repeated = new ArrayList<>();
		String slug = read(arguments, "organization", missing, repeated);
		String name = read(arguments, "name", missing, repeated);
		String email = read(arguments, "email", missing, repeated);
		String firstNames = read(arguments, "first-names", missing, repeated);
		String lastNames = read(arguments, "last-names", missing, repeated);
		if (!missing.isEmpty()) {
			out.println("No se creó ningún administrador. Faltan: " + String.join(" ", missing));
			return 1;
		}
		if (!repeated.isEmpty()) {
			out.println("No se creó ningún administrador. Están más de una vez: " + String.join(" ", repeated));
			return 1;
		}
		try {
			report(out, slug, service.create(slug, name, email, firstNames, lastNames));
			return 0;
		} catch (ProblemException problem) {
			out.println("No se creó ningún administrador. " + problem.getMessage());
		} catch (RuntimeException e) {
			log.error("El alta del primer administrador falló.", e);
			out.println("No se creó ningún administrador: falló el alta (ver el error de arriba).");
		}
		return 1;
	}

	private static String read(ApplicationArguments arguments, String parameter, List<String> missing,
			List<String> repeated) {
		List<String> values = arguments.getOptionValues(PREFIX + parameter);
		if (values != null && values.size() > 1) {
			repeated.add("--" + PREFIX + parameter);
		}
		String value = values == null || values.isEmpty() ? "" : values.getFirst();
		if (value.isBlank()) {
			missing.add("--" + PREFIX + parameter);
		}
		return value;
	}

	private static void report(PrintStream out, String slug, FirstAdmin admin) {
		out.println();
		out.println("Organización " + slug + (admin.organizationCreated() ? ": creada." : ": ya existía."));
		String what = switch (admin.outcome()) {
			case CREATED -> "Administrador creado, pendiente de activar: ";
			case LINK_REISSUED -> "Ese administrador ya estaba pendiente: el enlace anterior dejó de servir y se "
					+ "conserva el nombre cargado: ";
			case PENDING_REPLACED -> "Administrador pendiente de activar: ";
		};
		if (!admin.cancelled().isEmpty()) {
			out.println("Se anuló la invitación pendiente a: " + String.join(", ", admin.cancelled()));
		}
		out.println(what + admin.firstNames() + " " + admin.lastNames() + " <" + admin.email() + ">");
		out.println("Enlace para activar la cuenta y elegir la clave (vale "
				+ OneTimeToken.Purpose.ACTIVATION.ttl().toDays() + " días, sirve una vez):");
		out.println(admin.link());
		out.println("Correo: queda en la bandeja y este comando intenta mandarlo antes de terminar. Si aparece "
				+ "\"No se pudo mandar el correo\", lo reintenta la aplicación en marcha hasta 15 minutos desde "
				+ "ahora; el enlace de arriba sirve igual.");
		out.println();
	}
}
