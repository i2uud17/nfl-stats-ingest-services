package com.alensw.nflstats.scheduler;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class SchedulersConfig {
    // En Fase 6 agregamos @Scheduled(cron = ...) para jobs diarios/semanales.
}
