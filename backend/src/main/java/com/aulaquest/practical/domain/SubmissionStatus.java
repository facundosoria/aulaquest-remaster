package com.aulaquest.practical.domain;

/** Una entrega: en cola en {@code grading}, con nota, o fallida (tres trabajos sin poder correr). */
public enum SubmissionStatus {
	QUEUED,
	GRADED,
	FAILED
}
