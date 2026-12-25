package com.example.coldemail;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings under {@code cold-email:}. Links are public profile and project links; the phone number
 * comes only from the COLD_EMAIL_PHONE environment variable, so it is not in this public repo.
 */
@ConfigurationProperties(prefix = "cold-email")
public record ColdEmailProperties(
        boolean enabled,
        String cron,
        String zone,
        Duration lookback,
        Duration samePersonGap,
        Duration pauseBetween,
        Duration botWindow,
        String senderName,
        String phone,
        String contactEmail,
        String trackBaseUrl,
        Links links) {

    public ColdEmailProperties {
        cron = cron == null || cron.isBlank() ? "0 0 9 * * *" : cron;
        zone = zone == null || zone.isBlank() ? "Asia/Kolkata" : zone;
        lookback = lookback == null ? Duration.ofHours(24) : lookback;
        samePersonGap = samePersonGap == null ? Duration.ofDays(7) : samePersonGap;
        pauseBetween = pauseBetween == null ? Duration.ofSeconds(20) : pauseBetween;
        botWindow = botWindow == null ? Duration.ofMinutes(2) : botWindow;
        senderName = senderName == null || senderName.isBlank() ? "Anmol Mehla" : senderName;
        trackBaseUrl = trackBaseUrl == null || trackBaseUrl.isBlank() ? "https://chronicle09.vercel.app/r/" : trackBaseUrl;
        links = links == null ? new Links(null, null, null, null, null) : links;
    }

    public record Links(String chronicle, String coupon, String resume, String linkedin, String github) {
    }
}
