package com.aulaquest.platform.infrastructure.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Optional;

/** Una dirección IP o un rango CIDR, y cómo se lee una dirección escrita. Nunca consulta el DNS. */
record IpRange(byte[] network, int prefix) {

	static IpRange parse(String text) {
		int slash = text.indexOf('/');
		InetAddress address = address(slash < 0 ? text : text.substring(0, slash))
				.orElseThrow(() -> new IllegalArgumentException("No es una dirección IP ni un rango: " + text));
		int bits = address.getAddress().length * 8;
		int prefix = slash < 0 ? bits : Integer.parseInt(text.substring(slash + 1));
		if (prefix < 0 || prefix > bits) {
			throw new IllegalArgumentException("Prefijo fuera de rango: " + text);
		}
		return new IpRange(address.getAddress(), prefix);
	}

	boolean contains(InetAddress address) {
		byte[] bytes = address.getAddress();
		if (bytes.length != network.length) {
			return false;
		}
		int whole = prefix / 8;
		if (!Arrays.equals(bytes, 0, whole, network, 0, whole)) {
			return false;
		}
		int rest = prefix % 8;
		return rest == 0 || (bytes[whole] & 0xff) >> (8 - rest) == (network[whole] & 0xff) >> (8 - rest);
	}

	/** Vacío si el texto no es una dirección IPv4 o IPv6 escrita, sin puerto, corchetes ni zona. */
	static Optional<InetAddress> address(String text) {
		try {
			if (text.indexOf(':') < 0) {
				return ipv4(text);
			}
			if (!text.chars().allMatch(c -> c == ':' || c == '.' || Character.digit(c, 16) >= 0 && c < 128)) {
				return Optional.empty();
			}
			// Entre corchetes Java solo acepta un literal IPv6: no sale a resolver un nombre.
			return Optional.of(InetAddress.getByName("[" + text + "]"));
		} catch (UnknownHostException notAnAddress) {
			return Optional.empty();
		}
	}

	private static Optional<InetAddress> ipv4(String text) throws UnknownHostException {
		String[] parts = text.split("\\.", -1);
		if (parts.length != 4) {
			return Optional.empty();
		}
		byte[] bytes = new byte[4];
		for (int i = 0; i < 4; i++) {
			String part = parts[i];
			if (part.isEmpty() || part.length() > 3 || !part.chars().allMatch(c -> c >= '0' && c <= '9')
					|| Integer.parseInt(part) > 255) {
				return Optional.empty();
			}
			bytes[i] = (byte) Integer.parseInt(part);
		}
		return Optional.of(InetAddress.getByAddress(bytes));
	}
}
