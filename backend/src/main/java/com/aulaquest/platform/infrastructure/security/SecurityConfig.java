package com.aulaquest.platform.infrastructure.security;

import com.aulaquest.platform.spi.security.RequestAuthenticator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Cadena de seguridad base: autenticado es el default y público es la excepción. Un endpoint nuevo
 * nace cerrado; se abre anotándolo con {@code @PublicEndpoint}.
 *
 * <p>Quién es el usuario lo responde un {@code RequestAuthenticator} (lo implementa {@code identity}).
 * Qué puede hacer en cada endpoint lo decide {@link EndpointAccessInterceptor}.
 */
@Configuration
@EnableConfigurationProperties(SecuritySettings.class)
public class SecurityConfig {

	@Bean
	FilterRegistrationBean<BodyLimitFilter> bodyLimitFilter(SecuritySettings settings,
			@Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) {
		FilterRegistrationBean<BodyLimitFilter> registration =
				new FilterRegistrationBean<>(new BodyLimitFilter(settings.maxBodySize(), errors));
		registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
		return registration;
	}

	@Bean
	HandlerExceptionResolver bodyLimitExceptionResolver(
			@Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) {
		return new BodyLimitExceptionResolver(errors);
	}

	@Bean
	RateLimiter authRateLimiter(SecuritySettings settings) {
		SecuritySettings.RateLimit limit = settings.rateLimit();
		return new RateLimiter(limit.requests(), limit.window(), limit.maxAddresses(), System::nanoTime);
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, AuthenticationEntryPoint entryPoint,
			AccessDeniedHandler accessDeniedHandler, PublicEndpoints publicEndpoints, SecuritySettings settings,
			ObjectProvider<RequestAuthenticator> authenticators, RateLimiter authRateLimiter,
			@Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) throws Exception {
		http
				// La sesión viaja en cookies. La defensa contra pedidos armados por otro sitio no es el
				// token CSRF de Spring sino SameSite=Strict en las cookies y OriginCheckFilter.
				.csrf(csrf -> csrf.disable())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.exceptionHandling(exceptions -> exceptions
						.authenticationEntryPoint(entryPoint)
						.accessDeniedHandler(accessDeniedHandler))
				.addFilterBefore(new AuthenticationFilter(authenticators, errors), AnonymousAuthenticationFilter.class)
				.addFilterBefore(new OriginCheckFilter(new OriginPolicy(settings.allowedOrigins()), accessDeniedHandler),
						AuthenticationFilter.class)
				.addFilterBefore(new RateLimitFilter(authRateLimiter,
						new ClientKey(settings.rateLimit().trustedProxies()), errors), OriginCheckFilter.class)
				.authorizeHttpRequests(auth -> auth
						.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
						.requestMatchers(publicEndpoints).permitAll()
						.anyRequest().authenticated());
		return http.build();
	}
}
