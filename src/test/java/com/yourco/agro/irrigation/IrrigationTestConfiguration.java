package com.yourco.agro.irrigation;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@Import({IrrigationService.class, IrrigationHistoryService.class, IrrigationMoistureReadingRepository.class, IrrigationRepositories.class})
public class IrrigationTestConfiguration {}
