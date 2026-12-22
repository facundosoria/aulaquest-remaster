package com.aulaquest.ai.application;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.aulaquest.ai.domain.port.UsageDay;
import com.aulaquest.ai.domain.port.UsageRecords;
import com.aulaquest.platform.spi.error.ProblemException;
import com.aulaquest.platform.spi.error.ProblemType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** El consumo de la organización del hilo, por día UTC y función: sin textos ni personas. */
@Service
public class UsageService {

	/** Los dos extremos incluidos. */
	public static final int MAX_DAYS = 92;

	private final UsageRecords usage;

	public UsageService(UsageRecords usage) {
		this.usage = usage;
	}

	@Transactional(readOnly = true)
	public List<UsageDay> between(LocalDate from, LocalDate to) {
		if (!isUsable(from) || !isUsable(to) || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
			throw new ProblemException(ProblemType.VALIDATION_ERROR,
					"El rango va de 'from' a 'to', de hasta " + MAX_DAYS + " días.");
		}
		return usage.summarize(from, to);
	}

	/** Fechas que la base puede comparar. */
	private static boolean isUsable(LocalDate day) {
		return day.getYear() >= 1 && day.getYear() <= 9999;
	}
}
