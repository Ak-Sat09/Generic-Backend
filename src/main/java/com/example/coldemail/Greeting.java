package com.example.coldemail;

import java.util.Locale;
import java.util.Set;

/**
 * "Hi Kumud," when the address looks like a person's name, otherwise just "Hi,".
 * hr@, careers@, jobs@, names with numbers and the like are not people.
 */
final class Greeting {

    /** Whole parts of the name before @ that are never a person. */
    private static final Set<String> NOT_A_NAME = Set.of("hr", "ta", "cv", "jobs", "job", "team", "info", "mail", "hello", "hi",
            "contact", "admin", "office", "people", "talent", "careers", "career", "hiring", "apply", "resume", "resumes",
            "placement", "placements", "campus", "enquiry", "enquiries", "inquiry", "support", "help", "noreply", "reply",
            "recruit", "recruiter", "recruiters", "recruitment", "recruiting", "sales", "marketing", "business", "collabs",
            "collab", "connect", "work", "join", "joinus", "staffing", "talentacquisition", "humanresources", "accounts");
    /** Pieces that anywhere in the name mean it is not a person, e.g. "hrteam", "talentacq". */
    private static final String[] NOT_A_NAME_PARTS = {"career", "hiring", "recruit", "talent", "resume", "placement", "noreply",
            "no-reply", "support", "enquir", "inquir", "hrteam", "hrdept", "collab", "apply", "applications"};

    private Greeting() {
    }

    static String forEmail(String email) {
        String name = firstName(email);
        return name == null ? "Hi," : "Hi " + name + ",";
    }

    static String firstName(String email) {
        if (email == null || !email.contains("@")) return null;
        String local = email.substring(0, email.indexOf('@')).toLowerCase(Locale.ROOT);
        if (local.matches(".*\\d.*")) return null;
        for (String part : NOT_A_NAME_PARTS) {
            if (local.contains(part)) return null;
        }
        String[] parts = local.split("[._\\-+]");
        for (String part : parts) {
            if (NOT_A_NAME.contains(part)) return null;
        }
        String first = parts.length == 0 ? "" : parts[0];
        if (first.length() < 3 || first.length() > 12 || !first.matches("[a-z]+")) return null;
        return Character.toUpperCase(first.charAt(0)) + first.substring(1);
    }
}
