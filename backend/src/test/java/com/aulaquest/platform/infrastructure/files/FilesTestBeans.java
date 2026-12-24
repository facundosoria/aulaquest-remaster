package com.aulaquest.platform.infrastructure.files;

import com.aulaquest.platform.spi.files.FileStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Los trae {@code testsupport.ModuleTestBeans} al único contexto. */
@TestConfiguration(proxyBeanMethods = false)
public class FilesTestBeans {

	@Bean
	@Primary
	SwitchableFiles switchableFiles(@Qualifier("fileStore") FileStore configured) {
		return new SwitchableFiles(configured);
	}
}
