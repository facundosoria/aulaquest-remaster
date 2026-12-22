package com.aulaquest.grader.container;

import java.nio.charset.StandardCharsets;

/**
 * Los últimos bytes de un flujo, sin empezar en la mitad de un carácter
 * ({@code services/sandbox/grader-agent/src/main/java/ar/edu/utn/frc/tup/p4/agent/run/TailBuffer.java}).
 */
final class TailBuffer {

	private final byte[] data;
	private int length;
	private boolean cut;

	TailBuffer(int capacity) {
		data = new byte[capacity];
	}

	void append(byte[] chunk, int size) {
		int capacity = data.length;
		if (size >= capacity) {
			cut |= length > 0 || size > capacity;
			System.arraycopy(chunk, size - capacity, data, 0, capacity);
			length = capacity;
			return;
		}
		int overflow = length + size - capacity;
		if (overflow > 0) {
			System.arraycopy(data, overflow, data, 0, length - overflow);
			length -= overflow;
			cut = true;
		}
		System.arraycopy(chunk, 0, data, length, size);
		length += size;
	}

	String text() {
		int start = 0;
		// Un carácter UTF-8 cortado deja hasta 3 bytes de continuación al principio.
		while (cut && start < 3 && start < length && (data[start] & 0xC0) == 0x80) {
			start++;
		}
		return new String(data, start, length - start, StandardCharsets.UTF_8);
	}

	boolean truncated() {
		return cut;
	}
}
