package com.example.jobsearch;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Free plan: 200 requests a month. A request is counted before it is sent, so failed calls count too.
 * Days and months follow India time.
 */
@Component
class RequestLimiter {

    private final UsageStore store;
    private final JobSearchProperties properties;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    RequestLimiter(UsageStore store, JobSearchProperties properties) {
        this(store, properties, Clock.systemUTC());
    }

    RequestLimiter(UsageStore store, JobSearchProperties properties, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.clock = clock;
    }

    /** Counts one request, or throws when today's or this month's limit is reached. */
    void reserve() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of(properties.zone())));
        String month = today.toString().substring(0, 7);
        String day = String.valueOf(today.getDayOfMonth());
        if (!store.tryCount(month, day, properties.dailyLimit(), properties.monthlyLimit())) {
            long[] used = store.used(month, day);
            String which = used[1] >= properties.monthlyLimit()
                    ? "monthly limit of " + properties.monthlyLimit()
                    : "daily limit of " + properties.dailyLimit();
            throw new JobSearchException(HttpStatus.TOO_MANY_REQUESTS,
                    "Request limit reached (" + which + "). Used today " + used[0] + ", this month " + used[1] + ".");
        }
    }

    Usage usage() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of(properties.zone())));
        long[] used = store.used(today.toString().substring(0, 7), String.valueOf(today.getDayOfMonth()));
        return new Usage(used[0], properties.dailyLimit(), used[1], properties.monthlyLimit());
    }

    record Usage(long today, int dailyLimit, long month, int monthlyLimit) {
    }
}
