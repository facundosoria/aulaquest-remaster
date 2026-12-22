package com.aulaquest.grader.config;

import java.util.Arrays;
import java.util.Optional;

/** Los perfiles que el worker sabe nombrar: las claves de {@code grading.spi.GradingProfile} del monolito. */
public enum Profile {

	JAVA21_JUNIT("java21-junit"),
	NODE22_VITEST("node22-vitest"),
	JAVA21_SPRING("java21-spring"),
	DOTNET10_MSTEST("dotnet10-mstest");

	private final String key;

	Profile(String key) {
		this.key = key;
	}

	public String key() {
		return key;
	}

	public static Optional<Profile> byKey(String key) {
		return Arrays.stream(values()).filter(profile -> profile.key.equals(key)).findFirst();
	}
}
