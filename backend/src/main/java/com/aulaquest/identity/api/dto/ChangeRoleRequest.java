package com.aulaquest.identity.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param role el nombre de uno de los cuatro roles */
public record ChangeRoleRequest(@NotBlank @Size(max = 20) String role) {
}
