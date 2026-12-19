package com.aulaquest.economy.application;

import java.util.List;

/** Un concepto de ajuste, con su texto y para qué operaciones vale. */
public record ConceptLine(String concept, String label, List<String> operations) {
}
