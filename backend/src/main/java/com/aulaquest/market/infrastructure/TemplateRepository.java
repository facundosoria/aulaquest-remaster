package com.aulaquest.market.infrastructure;

import java.util.UUID;

import com.aulaquest.market.domain.Template;
import com.aulaquest.market.domain.port.Templates;
import org.springframework.data.repository.Repository;

public interface TemplateRepository extends Repository<Template, UUID>, Templates {
}
