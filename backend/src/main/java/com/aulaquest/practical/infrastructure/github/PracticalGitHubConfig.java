package com.aulaquest.practical.infrastructure.github;

import java.time.Clock;

import com.aulaquest.practical.domain.port.GitHost;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Lo único que sale de este paquete es el {@link GitHost}. */
@Configuration
@EnableConfigurationProperties(GitHubAppProperties.class)
class PracticalGitHubConfig {

	@Bean
	GitHost gitHost(GitHubAppProperties properties, Clock clock) {
		return new GitHubGitHost(GitHubSettings.of(properties), clock);
	}
}
