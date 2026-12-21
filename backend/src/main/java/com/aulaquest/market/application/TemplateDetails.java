package com.aulaquest.market.application;

import com.aulaquest.market.domain.Template;
import com.aulaquest.market.domain.rules.ItemType;
import com.aulaquest.market.domain.rules.Mechanics;

/** Lo que se muestra de una plantilla. */
public record TemplateDetails(String key, ItemType itemType, String name, String description, int defaultPrice,
		Mechanics defaults) {

	static TemplateDetails of(Template template) {
		return new TemplateDetails(template.key(), template.itemType(), template.name(), template.description(),
				template.defaultPrice(), template.defaults());
	}
}
