package com.yourco.agro.config;

import com.yourco.agro.farm.FarmBusinessDate;
import org.springframework.boot.autoconfigure.validation.ValidationConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ValidationConfig {
  // The server runs in UTC, where the next day begins at 19:00 in Colombia.
  @Bean
  ValidationConfigurationCustomizer farmDayValidation() {
    return configuration -> configuration.clockProvider(FarmBusinessDate::clock);
  }
}
