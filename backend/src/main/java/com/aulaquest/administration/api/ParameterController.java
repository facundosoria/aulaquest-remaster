package com.aulaquest.administration.api;

import java.util.List;
import java.util.Optional;

import com.aulaquest.administration.api.dto.ChangeParameterRequest;
import com.aulaquest.administration.api.dto.ParameterChangeResponse;
import com.aulaquest.administration.api.dto.ParameterResponse;
import com.aulaquest.administration.api.dto.ValidateParameterRequest;
import com.aulaquest.administration.api.dto.ValidationResponse;
import com.aulaquest.administration.application.ParameterChangeView;
import com.aulaquest.administration.application.ParameterService;
import com.aulaquest.administration.domain.AdministrationPermissions;
import com.aulaquest.administration.domain.ParameterKind;
import com.aulaquest.platform.spi.page.PageResponse;
import com.aulaquest.platform.spi.security.CurrentUser;
import com.aulaquest.platform.spi.security.RequirePermission;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Los parámetros de la organización de quien pregunta. */
@RestController
@RequestMapping("/api/v1/administration/parameters")
public class ParameterController {

	private final ParameterService parameters;

	public ParameterController(ParameterService parameters) {
		this.parameters = parameters;
	}

	@RequirePermission(AdministrationPermissions.PARAMETERS_READ)
	@GetMapping
	public List<ParameterResponse> list(@RequestParam Optional<ParameterKind> kind) {
		return parameters.list(kind).stream().map(ParameterResponse::of).toList();
	}

	@RequirePermission(AdministrationPermissions.PARAMETERS_READ)
	@GetMapping("/course-defaults")
	public List<ParameterResponse> courseDefaults() {
		return parameters.list(Optional.of(ParameterKind.COURSE)).stream().map(ParameterResponse::of).toList();
	}

	@RequirePermission(AdministrationPermissions.PARAMETERS_READ)
	@GetMapping("/{key}")
	public ParameterResponse get(@PathVariable String key) {
		return ParameterResponse.of(parameters.get(key));
	}

	@RequirePermission(AdministrationPermissions.PARAMETERS_WRITE)
	@PutMapping("/{key}")
	public ParameterResponse change(@PathVariable String key, @RequestBody ChangeParameterRequest request) {
		return ParameterResponse.of(parameters.change(key, request.value(), request.reason(),
				CurrentUser.require().accountId()));
	}

	@RequirePermission(AdministrationPermissions.PARAMETERS_WRITE)
	@DeleteMapping("/{key}")
	public ParameterResponse backToFactory(@PathVariable String key) {
		return ParameterResponse.of(parameters.backToFactory(key, CurrentUser.require().accountId()));
	}

	@RequirePermission(AdministrationPermissions.PARAMETERS_WRITE)
	@GetMapping("/{key}/history")
	public PageResponse<ParameterChangeResponse> history(@PathVariable String key,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		PageResponse<ParameterChangeView> history = parameters.history(key, page, size);
		return new PageResponse<>(history.items().stream().map(ParameterChangeResponse::of).toList(),
				history.page(), history.size(), history.totalItems());
	}

	@RequirePermission(AdministrationPermissions.PARAMETERS_READ)
	@PostMapping("/{key}/validate")
	public ValidationResponse validate(@PathVariable String key, @RequestBody ValidateParameterRequest request) {
		return ValidationResponse.of(parameters.validate(key, request.value()));
	}
}
