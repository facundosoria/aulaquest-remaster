package com.aulaquest.platform.spi.tenant;

import java.util.List;
import java.util.UUID;

/**
 * <b>Todas</b> las organizaciones, en cualquier estado, para lo que en {@code platform} no puede olvidarse de ninguna
 * (borrar lo que nadie usa). La implementa {@code identity}.
 */
public interface AllOrganizations {

	List<UUID> ids();
}
