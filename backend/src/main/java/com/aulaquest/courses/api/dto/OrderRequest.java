package com.aulaquest.courses.api.dto;

import java.util.List;
import java.util.UUID;

/** @param ids todo lo que hay, en el orden nuevo */
public record OrderRequest(List<UUID> ids) {
}
