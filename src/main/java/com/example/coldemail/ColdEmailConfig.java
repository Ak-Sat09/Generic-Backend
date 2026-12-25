package com.example.coldemail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Runs the cold email job every day at cold-email.cron (9 AM India time by default). */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(ColdEmailProperties.class)
class ColdEmailConfig {

    private static final Logger log = LoggerFactory.getLogger(ColdEmailConfig.class);

    private final ColdEmailService service;
    private final ColdEmailProperties properties;

    ColdEmailConfig(ColdEmailService service, ColdEmailProperties properties) {
        this.service = service;
        this.properties = properties;
    }

    @Scheduled(cron = "${cold-email.cron:0 0 9 * * *}", zone = "${cold-email.zone:Asia/Kolkata}")
    void daily() {
        if (!properties.enabled()) {
            log.info("Cold email is turned off (cold-email.enabled=false)");
            return;
        }
        try {
            service.run(false);
        } catch (RuntimeException e) {
            log.error("Cold email run failed: {}", e.toString());
        }
    }
}
