package com.aulaquest.administration.application;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.aulaquest.administration.domain.ParameterValue;
import com.aulaquest.administration.domain.SettingDefinition;
import com.aulaquest.administration.domain.SettingValue;
import com.aulaquest.administration.domain.port.SettingDefinitions;
import com.aulaquest.administration.domain.port.RowLocks;
import com.aulaquest.administration.domain.port.SettingValues;
import com.aulaquest.administration.domain.rules.ParameterRules;
import com.aulaquest.administration.domain.rules.RuleError;
import com.aulaquest.administration.domain.rules.SettingRules;
import com.aulaquest.administration.spi.OrganizationSettings;
import com.aulaquest.administration.spi.SettingsView;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import com.aulaquest.platform.spi.tenant.TenantScope;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los ajustes de la organización del hilo: idioma, zona horaria, formatos, reportes, logo y favicon. */
@Service
public class SettingService implements OrganizationSettings {

	private final SettingDefinitions definitions;
	private final SettingValues values;
	private final RowLocks locks;
	private final Clock clock;

	public SettingService(SettingDefinitions definitions, SettingValues values, RowLocks locks, Clock clock) {
		this.definitions = definitions;
		this.values = values;
		this.locks = locks;
		this.clock = clock;
	}

	/** Los ocho, ordenados por clave. */
	@Transactional(readOnly = true)
	public List<SettingView> list() {
		Map<String, SettingValue> own = values.findAll().stream()
				.collect(Collectors.toMap(SettingValue::key, Function.identity()));
		return definitions.findAllByOrderByKeyAsc().stream()
				.map(definition -> view(definition, Optional.ofNullable(own.get(definition.key()))))
				.toList();
	}

	/** Cada cambio sube la versión. No hay historial, como en el sistema viejo. */
	@Transactional
	public SettingView change(String key, Object value, UUID by) {
		SettingDefinition definition = definitions.findByKey(key)
				.orElseThrow(() -> new ProblemException(ProblemType.NOT_FOUND, "No existe el ajuste " + key + "."));
		List<RuleError> errors = SettingRules.check(key, value);
		if (!errors.isEmpty()) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR, "El valor no sirve para " + key + ".",
					Map.of("errors", errors));
		}
		String json = JsonValues.write(ParameterRules.normalize(value));
		Optional<SettingValue> current = locks.lockSetting(key);
		// Después del bloqueo, y en microsegundos, que es lo que guarda PostgreSQL: la respuesta dice lo mismo que
		// la base, y si esperó otro cambio, esta versión no queda con una hora anterior.
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		SettingValue saved;
		if (current.isPresent()) {
			saved = current.get();
			saved.change(json, by, now);
		} else {
			try {
				saved = values.saveAndFlush(new SettingValue(key, json, by, now));
			} catch (DataIntegrityViolationException e) {
				if (!UniqueKeys.violated(e, "administration_setting_value_key")) {
					throw e;
				}
				throw new ProblemException(ProblemType.CONCURRENT_MODIFICATION,
						"Otro cambio de este ajuste llegó primero. Volvé a cargarlo e intentá de nuevo.");
			}
		}
		return view(definition, Optional.of(saved));
	}

	@Override
	@Transactional(readOnly = true)
	public SettingsView current() {
		if (TenantScope.current().isEmpty()) {
			throw new IllegalStateException("Sin organización en el hilo no hay ajustes vigentes");
		}
		Map<String, Object> byKey = list().stream()
				.collect(Collectors.toMap(SettingView::key, view -> view.value() == null ? "" : view.value()));
		Map<?, ?> limits = (Map<?, ?>) byKey.get(SettingRules.REPORT_LIMITS);
		return new SettingsView((String) byKey.get(SettingRules.LANGUAGE), (String) byKey.get(SettingRules.TIME_ZONE),
				(String) byKey.get(SettingRules.DATE_TIME_FORMAT), (String) byKey.get(SettingRules.NUMBER_LOCALE),
				new SettingsView.ReportLimits(days(limits, "min_days"), days(limits, "default_days"), days(limits, "max_days")),
				(String) byKey.get(SettingRules.DEFAULT_CHART));
	}

	private static int days(Map<?, ?> limits, String field) {
		return ((Number) limits.get(field)).intValue();
	}

	private static SettingView view(SettingDefinition definition, Optional<SettingValue> own) {
		return new SettingView(definition.key(), definition.name(),
				JsonValues.read(own.map(SettingValue::valueJson).orElse(definition.defaultValueJson())),
				own.map(SettingValue::version).orElse(ParameterValue.FACTORY_VERSION),
				own.map(SettingValue::updatedAt).orElse(null));
	}
}
