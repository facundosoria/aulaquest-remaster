package com.aulaquest.theoretical.domain.rules;

/**
 * Los seis tipos del núcleo ({@code th/models/ItemType.java:28-43}), que se corrigen solos, y la respuesta abierta,
 * que corrige un profesor ({@code :98-102}). Los demás del viejo van con {@code theoretical-tipos}
 * ({@code PLAN.md} §11 n.º 151).
 */
public enum QuestionType {
	MULTIPLE_CHOICE,
	TRUE_FALSE,
	SHORT_ANSWER,
	NUMERIC,
	MATCHING,
	ORDERING,
	OPEN_ANSWER
}
