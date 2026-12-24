package com.example.jobsearch;

import java.util.regex.Pattern;

/** Works out {@link JobFit} and whether a job is a Java job. Whole words only. */
final class FitClassifier {

    private static final Pattern SENIOR = Pattern.compile("\\b(senior|sr|lead|manager|architect|principal)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern JUNIOR = Pattern.compile("\\b(fresher|freshers|intern|interns|internship|trainee|trainees|graduate|graduates)\\b", Pattern.CASE_INSENSITIVE);
    /** "Java" as a word; "JavaScript" is a different word, so it does not count. */
    private static final Pattern JAVA = Pattern.compile("\\bjava\\b", Pattern.CASE_INSENSITIVE);

    private FitClassifier() {
    }

    /** Checked in this order: TOO_SENIOR, then MATCH, then CHECK. */
    static JobFit fit(Integer minExperience, String title) {
        String t = title == null ? "" : title;
        if ((minExperience != null && minExperience >= 2) || SENIOR.matcher(t).find()) return JobFit.TOO_SENIOR;
        if ((minExperience != null && minExperience <= 1) || JUNIOR.matcher(t).find()) return JobFit.MATCH;
        return JobFit.CHECK;
    }

    static boolean javaJob(String title, String description) {
        return (title != null && JAVA.matcher(title).find()) || (description != null && JAVA.matcher(description).find());
    }
}
