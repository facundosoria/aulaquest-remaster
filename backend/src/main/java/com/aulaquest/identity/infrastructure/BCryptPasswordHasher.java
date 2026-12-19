package com.aulaquest.identity.infrastructure;

import com.aulaquest.identity.application.IdentitySettings;
import com.aulaquest.identity.domain.port.PasswordHasher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class BCryptPasswordHasher implements PasswordHasher {

	private final BCryptPasswordEncoder encoder;

	public BCryptPasswordHasher(IdentitySettings settings) {
		this.encoder = new BCryptPasswordEncoder(settings.bcryptStrength());
	}

	@Override
	public String hash(String password) {
		return encoder.encode(password);
	}

	@Override
	public boolean matches(String password, String hash) {
		return encoder.matches(password, hash);
	}
}
