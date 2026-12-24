package com.aulaquest.chat.domain.port;

import java.util.List;

import com.aulaquest.chat.domain.KeyUse;

/** Con qué claves escribió alguna vez la instalación. */
public interface KeyUses {

	List<KeyUse> findAll();

	KeyUse save(KeyUse use);
}
