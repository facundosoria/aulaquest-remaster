package com.aulaquest;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class AulaQuestApplication {

	public static void main(String[] args) {
		// El driver de PostgreSQL manda la zona de la JVM al conectar, y el alias que elige Windows
		// (America/Buenos_Aires) no existe en el tzdata de la imagen. Los instantes se guardan en UTC.
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
		SpringApplication.run(AulaQuestApplication.class, args);
	}
}
