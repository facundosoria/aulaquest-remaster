package com.aulaquest.administration.application;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.administration.domain.ParameterChange;
import com.aulaquest.administration.domain.ParameterDefinition;
import com.aulaquest.administration.domain.ParameterKind;
import com.aulaquest.administration.domain.ParameterStatus;
import com.aulaquest.administration.domain.ParameterValue;
import com.aulaquest.administration.domain.port.ParameterChanges;
import com.aulaquest.administration.domain.port.ParameterDefinitions;
import com.aulaquest.administration.domain.port.ParameterValues;
import com.aulaquest.administration.domain.port.RowLocks;
import com.aulaquest.administration.domain.rules.ParameterRules;
import com.aulaquest.administration.domain.rules.RuleError;
import com.aulaquest.administration.domain.rules.ValueRule;
import com.aulaquest.administration.spi.Parameters;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.page.Pages;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los parámetros de la organización del hilo: verlos, cambiarlos, volverlos a fábrica, su historial,
 * y el valor vigente para los demás módulos ({@link Parameters}).
 */
@Service
public class ParameterService implements Parameters {

	private final ParameterDefinitions definitions;
	private final ParameterValues values;
	private final ParameterChanges changes;
	private final RowLocks locks;
	private final Clock clock;

	public ParameterService(ParameterDefinitions definitions, ParameterValues values, ParameterChanges changes,
			RowLocks locks, Clock clock) {
		this.definitions = definitions;
		this.values = values;
		this.changes = changes;
		this.locks = locks;
		this.clock = clock;
	}

	/** Todo el catálogo, o solo los de un tipo, ordenado por clave. */
	@Transactional(readOnly = true)
	public List<ParameterView> list(Optional<ParameterKind> kind) {
		Map<String, ParameterValue> own = values.findAll().stream()
				.collect(Collectors.toMap(ParameterValue::key, Function.identity()));
		return definitions.findByStatusOrderByKeyAsc(ParameterStatus.ACTIVE).stream()
				.filter(definition -> kind.map(wanted -> definition.kind() == wanted).orElse(true))
				.map(definition -> view(definition, Optional.ofNullable(own.get(definition.key()))))
				.toList();
	}

	@Transactional(readOnly = true)
	public ParameterView get(String key) {
		ParameterDefinition definition = definition(key);
		return view(definition, values.findByKey(key));
	}

	/**
	 * Cambia el valor. Dos cambios a la vez del mismo parámetro se hacen uno después del otro (la fila
	 * queda bloqueada); si es el primer cambio y no hay fila que bloquear, el segundo recibe 409.
	 */
	@Transactional
	public ParameterView change(String key, Object value, String reason, UUID by) {
		ParameterDefinition definition = editable(key);
		List<RuleError> errors = new ArrayList<>(ParameterRules.check(ruleOf(definition), value));
		if (reason != null && reason.length() > ParameterChange.MAX_REASON) {
			errors.add(new RuleError("reason", "El motivo admite hasta " + ParameterChange.MAX_REASON + " caracteres."));
		}
		if (!errors.isEmpty()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El valor no cumple la regla de " + key + ".",
					Map.of("errors", errors));
		}
		String json = JsonValues.write(ParameterRules.normalize(value));
		Optional<ParameterValue> current = locks.lockParameter(key);
		// La hora, después del bloqueo: si esperó otro cambio, esta versión no queda con una hora anterior.
		Instant now = now();
		String previous = current.filter(ParameterValue::hasOwnValue).map(ParameterValue::valueJson)
				.orElse(definition.defaultValueJson());
		ParameterValue saved;
		if (current.isPresent()) {
			saved = current.get();
			saved.change(json, by, now);
		} else {
			saved = firstChange(new ParameterValue(key, json, by, now));
		}
		record(new ParameterChange(key, saved.version(), json, previous, reason, by, now));
		return view(definition, Optional.of(saved));
	}

	/** Borra el valor propio: vuelve a regir el de fábrica, con una versión más. */
	@Transactional
	public ParameterView backToFactory(String key, UUID by) {
		ParameterDefinition definition = editable(key);
		ParameterValue current = locks.lockParameter(key).filter(ParameterValue::hasOwnValue)
				.orElseThrow(() -> new ProblemException(ProblemType.CONFLICT, "El parámetro ya tiene el valor de fábrica."));
		String previous = current.valueJson();
		Instant now = now();
		current.backToFactory(by, now);
		record(new ParameterChange(key, current.version(), definition.defaultValueJson(), previous,
				ParameterChange.OVERRIDE_REMOVED, by, now));
		return view(definition, Optional.of(current));
	}

	/**
	 * Las versiones de la más nueva a la más vieja. La última es la 1, el valor de fábrica, que no
	 * tiene fila: se agrega al final de la última página.
	 */
	@Transactional(readOnly = true)
	public PageResponse<ParameterChangeView> history(String key, int page, int size) {
		ParameterDefinition definition = definition(key);
		Page<ParameterChange> rows = changes.findByKeyOrderByVersionDesc(key,
				Pages.request(page, size, Sort.unsorted()));
		List<ParameterChangeView> items = new ArrayList<>(rows.getContent().stream()
				.map(row -> new ParameterChangeView(row.version(), JsonValues.read(row.valueJson()),
						JsonValues.read(row.previousValueJson()), row.reason(), row.changedBy(), row.changedAt()))
				.toList());
		long recorded = rows.getTotalElements();
		long offset = (long) page * size;
		if (offset <= recorded && offset + size > recorded) {
			items.add(new ParameterChangeView(ParameterValue.FACTORY_VERSION,
					JsonValues.read(definition.defaultValueJson()), null, "", null, null));
		}
		return new PageResponse<>(items, page, size, recorded + 1);
	}

	/** Si el valor se aceptaría. No guarda nada. */
	@Transactional(readOnly = true)
	public ValidationView validate(String key, Object value) {
		return ValidationView.of(ParameterRules.check(ruleOf(definition(key)), value));
	}

	@Override
	@Transactional(readOnly = true)
	public <T> T effective(String key, Class<T> type) {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no hay valor vigente de " + key);
		}
		ParameterDefinition definition = definitions.findByKeyAndStatus(key, ParameterStatus.ACTIVE)
				.orElseThrow(() -> new IllegalArgumentException("No existe el parámetro " + key));
		return convert(key, effectiveValue(definition, values.findByKey(key)), type);
	}

	@Override
	@Transactional(readOnly = true)
	public Map<String, Object> courseDefaults() {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no hay valores vigentes");
		}
		Map<String, Object> defaults = new LinkedHashMap<>();
		list(Optional.of(ParameterKind.COURSE)).forEach(parameter -> defaults.put(parameter.key(), parameter.value()));
		return defaults;
	}

	/** En microsegundos, que es lo que guarda PostgreSQL: la respuesta dice lo mismo que la base. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private ParameterDefinition definition(String key) {
		return definitions.findByKeyAndStatus(key, ParameterStatus.ACTIVE)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe el parámetro " + key + "."));
	}

	private ParameterDefinition editable(String key) {
		ParameterDefinition definition = definition(key);
		if (!definition.editableByOrganization()) {
			throw new ProblemException(ProblemType.FORBIDDEN,
					key + " es de la plataforma: una organización no lo cambia.");
		}
		return definition;
	}

	private ParameterValue firstChange(ParameterValue value) {
		try {
			return values.saveAndFlush(value);
		} catch (DataIntegrityViolationException e) {
			if (!UniqueKeys.violated(e, "administration_parameter_value_key")) {
				throw e;
			}
			throw concurrent();
		}
	}

	private void record(ParameterChange change) {
		try {
			changes.saveAndFlush(change);
		} catch (DataIntegrityViolationException e) {
			if (!UniqueKeys.violated(e, "administration_parameter_change_version_key")) {
				throw e;
			}
			throw concurrent();
		}
	}

	private static ProblemException concurrent() {
		return new ProblemException(ProblemType.CONCURRENT_MODIFICATION,
				"Otro cambio de este parámetro llegó primero. Volvé a cargarlo e intentá de nuevo.");
	}

	private static ValueRule ruleOf(ParameterDefinition definition) {
		return ValueRule.of(definition.valueType(), JsonValues.readObject(definition.rulesJson()));
	}

	private static Object effectiveValue(ParameterDefinition definition, Optional<ParameterValue> own) {
		return JsonValues.read(own.filter(ParameterValue::hasOwnValue).map(ParameterValue::valueJson)
				.orElse(definition.defaultValueJson()));
	}

	private static ParameterView view(ParameterDefinition definition, Optional<ParameterValue> own) {
		return new ParameterView(definition.key(), definition.name(), definition.description(), definition.kind(),
				definition.valueType(), definition.scope(), definition.editableByOrganization(),
				effectiveValue(definition, own),
				own.map(ParameterValue::version).orElse(ParameterValue.FACTORY_VERSION),
				own.map(ParameterValue::updatedAt).orElse(null), own.map(ParameterValue::updatedBy).orElse(null));
	}

	/** El valor como lo pide otro módulo. Un tipo que no corresponde es un error de programación. */
	static <T> T convert(String key, Object value, Class<T> type) {
		Object converted = switch (value) {
			case Number number when type == Integer.class && isIntegral(number)
					&& number.longValue() >= Integer.MIN_VALUE && number.longValue() <= Integer.MAX_VALUE ->
					number.intValue();
			case Number number when type == Long.class && isIntegral(number) -> number.longValue();
			case Number number when type == BigDecimal.class -> new BigDecimal(number.toString());
			case Boolean flag when type == Boolean.class -> flag;
			case String text when type == String.class -> text;
			case List<?> list when type == List.class -> List.copyOf(list);
			case Map<?, ?> map when type == Map.class -> Map.copyOf(map);
			case null, default -> throw new IllegalArgumentException(
					key + " vale " + value + " y no se puede leer como " + type.getSimpleName());
		};
		return type.cast(converted);
	}

	private static boolean isIntegral(Number number) {
		return number instanceof Integer || number instanceof Long || number instanceof Short || number instanceof Byte
				|| number instanceof BigInteger integer && integer.bitLength() < 64;
	}
}
