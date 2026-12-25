package com.aulaquest.platform.infrastructure.security;

import com.aulaquest.platform.spi.security.OpenAttempts;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class EndpointAccessConfig implements WebMvcConfigurer {

	private final ObjectProvider<OpenAttempts> openAttempts;

	public EndpointAccessConfig(ObjectProvider<OpenAttempts> openAttempts) {
		this.openAttempts = openAttempts;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(new EndpointAccessInterceptor(openAttempts));
	}
}
