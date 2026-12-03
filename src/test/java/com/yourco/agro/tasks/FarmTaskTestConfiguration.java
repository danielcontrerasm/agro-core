package com.yourco.agro.tasks;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@Import({TaskService.class, FarmTaskRepository.class})
public class FarmTaskTestConfiguration {}
