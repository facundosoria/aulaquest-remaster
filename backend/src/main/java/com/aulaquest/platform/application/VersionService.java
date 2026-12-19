package com.aulaquest.platform.application;

import com.aulaquest.platform.domain.BuildVersion;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class VersionService {

	private final BuildVersion current;

	public VersionService(
			@Value("${spring.application.name}") String application,
			@Value("${aulaquest.version}") String version) {
		this.current = new BuildVersion(application, version);
	}

	public BuildVersion current() {
		return current;
	}
}
