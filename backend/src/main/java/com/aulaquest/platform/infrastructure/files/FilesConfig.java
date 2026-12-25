package com.aulaquest.platform.infrastructure.files;

import java.time.Clock;

import com.aulaquest.platform.spi.files.FileStore;
import com.aulaquest.platform.spi.files.FileTransfers;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(FileSettings.class)
public class FilesConfig {

	@Bean
	FileStore fileStore(FileSettings settings) {
		return new DiskFileStore(settings.dir(),
				root -> new DiskFileStore.Space(root.toFile().getUsableSpace(), root.toFile().getTotalSpace()));
	}

	@Bean
	FileTransfers fileTransfers(Clock clock) {
		return new LimitedFileTransfers(clock);
	}
}
