package com.aulaquest.grading.domain;

/**
 * El estado de la entrada de un trabajo en la cola. {@code QUEUED} espera worker; {@code RUNNING} lo tiene un worker
 * con su lease; {@code CLOSED} terminó: no cuenta en ningún cupo y queda para reconocer el lease de un resultado que
 * se manda otra vez.
 */
public enum EntryStatus {
	QUEUED, RUNNING, CLOSED
}
