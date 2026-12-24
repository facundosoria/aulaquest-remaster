package com.aulaquest.market.api.dto;

import com.aulaquest.market.application.TemplateDetails;
import com.aulaquest.market.domain.rules.ItemType;

public record TemplateResponse(String key, ItemType itemType, String name, String description, int defaultPrice,
		MechanicsBody defaults, boolean sellable) {

	public static TemplateResponse of(TemplateDetails template) {
		return new TemplateResponse(template.key(), template.itemType(), template.name(), template.description(),
				template.defaultPrice(), MechanicsBody.of(template.defaults()), template.sellable());
	}
}
