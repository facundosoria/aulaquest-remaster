package com.aulaquest.identity.api;

import com.aulaquest.identity.api.dto.RegistrationRequest;
import com.aulaquest.identity.application.RegistrationService;
import com.aulaquest.platform.spi.security.PublicEndpoint;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class RegistrationController {

	private final RegistrationService registrations;

	public RegistrationController(RegistrationService registrations) {
		this.registrations = registrations;
	}

	/** Responde lo mismo esté o no el correo en la lista: si está, le llega un correo. */
	@PublicEndpoint
	@PostMapping("/registration")
	public ResponseEntity<Void> register(@Valid @RequestBody RegistrationRequest request) {
		registrations.request(request.organization(), request.invitationCode(), request.email());
		return ResponseEntity.accepted().build();
	}
}
