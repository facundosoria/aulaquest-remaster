package com.aulaquest.grading.spi;

/**
 * El estado de un trabajo: {@code QUEUED} → {@code RUNNING} → {@code DONE} o {@code INFRA_FAILED}. Un trabajo
 * cuyo lease vence la primera vez vuelve a {@code QUEUED}; la segunda queda {@code INFRA_FAILED}.
 */
public enum JobStatus {
	QUEUED, RUNNING, DONE, INFRA_FAILED
}
