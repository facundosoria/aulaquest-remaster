package com.aulaquest.ai.domain.port;

import java.time.LocalDate;
import java.util.List;

import com.aulaquest.ai.domain.UsageRecord;
import org.springframework.data.jpa.repository.Query;

/** El consumo de la organización del hilo. */
public interface UsageRecords {

	UsageRecord save(UsageRecord record);

	/** Sumado por día y función, con los dos extremos incluidos. */
	@Query("select new com.aulaquest.ai.domain.port.UsageDay(u.day, u.aiFunction, count(u),"
			+ " sum(case when u.outcome = com.aulaquest.ai.domain.UsageRecord.Outcome.OK then 0 else 1 end),"
			+ " sum(u.inputTokens), sum(u.outputTokens), sum(u.costUsd))"
			+ " from AiUsage u where u.day between :from and :to"
			+ " group by u.day, u.aiFunction order by u.day, u.aiFunction")
	List<UsageDay> summarize(LocalDate from, LocalDate to);
}
