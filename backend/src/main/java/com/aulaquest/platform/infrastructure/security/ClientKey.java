package com.aulaquest.platform.infrastructure.security;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * A quién se le cuenta un pedido: la dirección de la conexión. {@code X-Forwarded-For} se cree solo si
 * la conexión viene de un proxy de confianza, y se recorre de derecha a izquierda hasta la primera
 * dirección que no lo sea: lo que está más a la izquierda lo pudo escribir el cliente.
 */
final class ClientKey {

	private final List<IpRange> trustedProxies;

	ClientKey(List<String> trustedProxies) {
		this.trustedProxies = trustedProxies.stream()
				.map(String::strip)
				.filter(text -> !text.isEmpty())
				.map(IpRange::parse)
				.toList();
	}

	/**
	 * @param remoteAddress la dirección de la conexión
	 * @param forwardedFor los encabezados {@code X-Forwarded-For}, en el orden en que llegaron
	 */
	String of(String remoteAddress, List<String> forwardedFor) {
		int zone = remoteAddress.indexOf('%');
		Optional<InetAddress> connection =
				IpRange.address(zone < 0 ? remoteAddress : remoteAddress.substring(0, zone));
		if (connection.isEmpty()) {
			return remoteAddress;
		}
		InetAddress client = connection.get();
		if (isTrusted(client) && !forwardedFor.isEmpty()) {
			String[] chain = String.join(",", forwardedFor).split(",", -1);
			for (int i = chain.length - 1; i >= 0; i--) {
				Optional<InetAddress> previous = IpRange.address(chain[i].strip());
				if (previous.isEmpty()) {
					// Basura: no se sigue leyendo; queda la última dirección que sí se pudo creer.
					break;
				}
				client = previous.get();
				if (!isTrusted(client)) {
					break;
				}
			}
		}
		return group(client);
	}

	private boolean isTrusted(InetAddress address) {
		return trustedProxies.stream().anyMatch(range -> range.contains(address));
	}

	/** En IPv6 un cliente suele tener un /64 entero: se cuenta por prefijo y no por dirección. */
	private static String group(InetAddress address) {
		if (!(address instanceof Inet6Address)) {
			return address.getHostAddress();
		}
		try {
			byte[] prefix = Arrays.copyOf(Arrays.copyOf(address.getAddress(), 8), 16);
			return InetAddress.getByAddress(prefix).getHostAddress() + "/64";
		} catch (UnknownHostException impossible) {
			throw new IllegalStateException(impossible);
		}
	}
}
