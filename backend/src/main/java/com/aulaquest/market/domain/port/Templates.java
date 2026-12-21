package com.aulaquest.market.domain.port;

import java.util.List;
import java.util.Optional;

import com.aulaquest.market.domain.Template;

/** Las plantillas de la plataforma. Son de todas las organizaciones: no se filtran por la del hilo. */
public interface Templates {

	List<Template> findAllByOrderByTemplateKeyAsc();

	Optional<Template> findByTemplateKey(String templateKey);
}
