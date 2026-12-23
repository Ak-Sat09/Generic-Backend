package com.example.jobsearch;

/** The request counter, kept in the database so a restart never resets it. */
interface UsageStore {

    /**
     * Adds one request for {@code day} in {@code month}, only if the day is below {@code dailyLimit} and
     * the month below {@code monthlyLimit}. Must be atomic.
     *
     * @return true when counted (the call may go ahead), false when a limit is reached
     */
    boolean tryCount(String month, String day, int dailyLimit, int monthlyLimit);

    /** Requests counted so far: [today, this month]. */
    long[] used(String month, String day);
}
