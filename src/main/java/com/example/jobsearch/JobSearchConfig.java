package com.example.jobsearch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.CronTrigger;

import java.time.ZoneId;

/**
 * Registers one scheduled run per batch in application.yaml, so adding or moving a run time is a
 * config change only.
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(JobSearchProperties.class)
class JobSearchConfig implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(JobSearchConfig.class);

    private final JobSearchProperties properties;
    private final JobSearchService service;

    JobSearchConfig(JobSearchProperties properties, JobSearchService service) {
        this.properties = properties;
        this.service = service;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        if (!properties.enabled()) {
            log.info("Job search is turned off (jobsearch.enabled=false)");
            return;
        }
        ZoneId zone = ZoneId.of(properties.zone());
        for (JobSearchProperties.Batch batch : properties.batches()) {
            if (batch.cron() == null || batch.searches().isEmpty()) continue;
            registrar.addCronTask(new CronTask(() -> service.runBatch(batch), new CronTrigger(batch.cron(), zone)));
            log.info("Job search '{}' scheduled at '{}' ({}), {} searches", batch.name(), batch.cron(), zone, batch.searches().size());
        }
    }
}
