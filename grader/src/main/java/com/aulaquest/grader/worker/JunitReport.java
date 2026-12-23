package com.aulaquest.grader.worker;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Cuenta las pruebas del {@code TEST-junit-jupiter.xml} de una suite. Lo pudo escribir el alumno: sin DTD ni
 * entidades externas, solo los elementos que escribe la consola y cada uno en su lugar, y con los totales de la raíz
 * iguales a lo contado. De los textos no se guarda nada.
 */
final class JunitReport {

	static final int MAX_TESTS = 100_000;

	/** @param broken las que fallaron o dieron error; una salteada no es aprobada ni rota */
	record Counts(int total, int passed, int broken) {
	}

	private static final Map<String, Set<String>> ALLOWED = Map.of(
			"", Set.of("testsuite"),
			"testsuite", Set.of("properties", "testcase", "system-out", "system-err"),
			"properties", Set.of("property"),
			"testcase", Set.of("skipped", "failure", "error", "system-out", "system-err"));

	private JunitReport() {
	}

	/** @return vacío si no es un informe como el de la consola */
	static Optional<Counts> read(byte[] xml) {
		Reader reader = new Reader();
		try {
			SAXParserFactory factory = SAXParserFactory.newDefaultInstance();
			factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
			// Sin DOCTYPE no hay entidades que declarar, ni internas ni externas.
			factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
			factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
			factory.newSAXParser().parse(new ByteArrayInputStream(xml), reader);
			return reader.counts();
		} catch (SAXException | IOException | RuntimeException e) {
			return Optional.empty();
		} catch (ParserConfigurationException e) {
			throw new IllegalStateException("El JDK no trae un lector de XML que se pueda cerrar.", e);
		}
	}

	private static final class Reader extends DefaultHandler {

		private final Deque<String> open = new ArrayDeque<>();
		private int[] declared;
		private int total;
		private int skipped;
		private int failures;
		private int errors;
		/** El resultado del caso abierto; nulo si aprobó. */
		private String outcome;

		@Override
		public void startElement(String uri, String localName, String name, Attributes attributes) throws SAXException {
			String parent = open.isEmpty() ? "" : open.peek();
			if (!ALLOWED.getOrDefault(parent, Set.of()).contains(name)) {
				throw new SAXException("Un elemento que no va ahí.");
			}
			open.push(name);
			switch (name) {
				case "testsuite" -> declared = new int[] { number(attributes, "tests"), number(attributes, "skipped"),
						number(attributes, "failures"), number(attributes, "errors") };
				case "testcase" -> {
					if (++total > MAX_TESTS) {
						throw new SAXException("Demasiadas pruebas.");
					}
					outcome = null;
				}
				case "skipped", "failure", "error" -> {
					if (outcome != null) {
						throw new SAXException("Dos resultados en una prueba.");
					}
					outcome = name;
				}
				default -> {
					// Propiedades y salidas: no se leen.
				}
			}
		}

		@Override
		public void endElement(String uri, String localName, String name) {
			open.pop();
			if (name.equals("testcase") && outcome != null) {
				switch (outcome) {
					case "skipped" -> skipped++;
					case "failure" -> failures++;
					default -> errors++;
				}
			}
		}

		private static int number(Attributes attributes, String name) throws SAXException {
			String value = attributes.getValue(name);
			if (value == null || !value.matches("[0-9]{1,6}")) {
				throw new SAXException("Falta un total.");
			}
			return Integer.parseInt(value);
		}

		Optional<Counts> counts() {
			if (declared == null || declared[0] != total || declared[1] != skipped || declared[2] != failures
					|| declared[3] != errors) {
				return Optional.empty();
			}
			return Optional.of(new Counts(total, total - skipped - failures - errors, failures + errors));
		}
	}
}
