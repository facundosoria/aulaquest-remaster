package com.aulaquest.identity.infrastructure;

import java.io.PrintStream;
import java.util.List;

import com.aulaquest.identity.application.AdminRecoveryService;
import com.aulaquest.identity.application.AdminRecoveryService.Issued;
import com.aulaquest.platform.spi.error.ProblemException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;

/**
 * El comando para un administrador que perdió su correo: emite un código y lo escribe solo en {@code out}, nunca al
 * log. No recibe ninguna clave: los argumentos de un proceso se ven en la lista de procesos.
 */
public class RecoverAdminCommand {

	public static final String PREFIX = "aulaquest.identity.recover-admin.";

	private static final Logger log = LoggerFactory.getLogger(RecoverAdminCommand.class);

	private final AdminRecoveryService service;

	public RecoverAdminCommand(AdminRecoveryService service) {
		this.service = service;
	}

	/** @return el código de salida del proceso: 0 si se emitió un código */
	public int execute(ApplicationArguments arguments, PrintStream out) {
		List<String> slug = values(arguments, "organization");
		List<String> email = values(arguments, "email");
		if (slug.size() != 1 || email.size() != 1 || slug.getFirst().isBlank() || email.getFirst().isBlank()) {
			out.println("No se emitió ningún código. Van una sola vez cada uno: --" + PREFIX + "organization --" + PREFIX
					+ "email");
			return 1;
		}
		try {
			Issued issued = service.issue(slug.getFirst(), email.getFirst());
			out.println();
			out.println("Código para recuperar la cuenta de " + issued.email() + ". Vence " + issued.expiresAt()
					+ " y sirve una vez:");
			out.println(issued.code());
			out.println("Antes de entregarlo, comprobá por otro medio que quien lo pide es esa persona: con él se eligen "
					+ "el correo y la clave de la cuenta.");
			out.println("Se usa con POST /api/v1/auth/admin-recovery {\"token\", \"email\", \"password\"}.");
			out.println();
			return 0;
		} catch (ProblemException problem) {
			out.println("No se emitió ningún código. " + problem.getMessage());
		} catch (RuntimeException e) {
			log.error("La recuperación del administrador falló.", e);
			out.println("No se emitió ningún código: falló el comando (ver el error de arriba).");
		}
		return 1;
	}

	private static List<String> values(ApplicationArguments arguments, String parameter) {
		List<String> values = arguments.getOptionValues(PREFIX + parameter);
		return values == null ? List.of() : values;
	}
}
