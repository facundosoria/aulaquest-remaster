package com.aulaquest.grading.infrastructure;

import com.aulaquest.grading.application.WorkerCredential;
import com.aulaquest.grading.application.WorkerService;
import com.aulaquest.grading.application.WorkerSettings;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** La credencial del worker y su puerta, para todo lo que cuelga del prefijo del API del worker. */
@Configuration
@EnableConfigurationProperties(WorkerSettings.class)
public class GradingWebConfig implements WebMvcConfigurer {

	private final WorkerCredential credential;
	private final WorkerService worker;

	GradingWebConfig(WorkerCredential credential, WorkerService worker) {
		this.credential = credential;
		this.worker = worker;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(new WorkerGate(credential, worker))
				.addPathPatterns(WorkerGate.PREFIX, WorkerGate.PREFIX + "/**");
	}
}
