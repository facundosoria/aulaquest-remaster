package com.aulaquest.economy.domain.rules;

import java.util.EnumSet;
import java.util.Set;

/**
 * Por qué un docente da o quita monedas a mano. La lista, sus textos y para qué operación vale cada
 * uno son los del viejo ({@code acc/dtos/coins/CoinGrantConcept.java:9-39}). {@link #OTHER} vale para
 * las dos y es el único que lleva un motivo escrito.
 */
public enum GrantConcept {
	WELCOME_PACKAGE("Paquete de bienvenida", GrantOperation.CREDIT),
	CLASS_PARTICIPATION("Participación en clase", GrantOperation.CREDIT),
	CLASS_WORK("Trabajo en clase", GrantOperation.CREDIT),
	WEEKLY_QUIZ("Cuestionario semanal", GrantOperation.CREDIT),
	PRACTICAL_WORK("Trabajo práctico", GrantOperation.CREDIT),
	MIDTERM_PASSED("Parcial aprobado", GrantOperation.CREDIT),
	RETAKE_PASSED("Recuperatorio aprobado", GrantOperation.CREDIT),
	GROUP_PROJECT("Proyecto grupal", GrantOperation.CREDIT),
	PEER_HELP("Ayuda a compañeros", GrantOperation.CREDIT),
	ATTENDANCE("Asistencia destacada", GrantOperation.CREDIT),
	SPECIAL_RECOGNITION("Reconocimiento especial", GrantOperation.CREDIT),
	ERROR_COMPENSATION("Compensación por un error", GrantOperation.CREDIT),
	CREDIT_CORRECTION("Corrección de una acreditación", GrantOperation.DEBIT),
	LATE_SUBMISSION("Entrega fuera de término", GrantOperation.DEBIT),
	RULES_BREACH("Incumplimiento de las normas de la cursada", GrantOperation.DEBIT),
	/** Ninguno de los anteriores: quien hace el ajuste escribe el motivo. */
	OTHER("Otro motivo", GrantOperation.CREDIT, GrantOperation.DEBIT);

	private final String label;
	private final Set<GrantOperation> operations;

	GrantConcept(String label, GrantOperation first, GrantOperation... rest) {
		this.label = label;
		this.operations = Set.copyOf(EnumSet.of(first, rest));
	}

	public String label() {
		return label;
	}

	/** Para qué operaciones vale, en el orden de {@link GrantOperation}. */
	public Set<GrantOperation> operations() {
		return EnumSet.copyOf(operations);
	}

	public boolean admits(GrantOperation operation) {
		return operations.contains(operation);
	}

	public boolean requiresReason() {
		return this == OTHER;
	}
}
