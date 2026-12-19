package com.aulaquest.platform.infrastructure.time;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Habilita las tareas programadas de los módulos. Suponen una sola instancia de la aplicación. */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
