package com.company.oms.integration.imports.tracking.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(ImportJobTrackingProperties.class)
public class ImportJobTrackingConfiguration {
}
