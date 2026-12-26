package com.example.jobsearch;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Job alert mails we can read. Each platform has its own job link (which gives a stable job id) and its own
 * order of title / company / location in the mail.
 */
enum AlertPlatform {

    HIRIST("Hirist", List.of("hirist"), true,
            Pattern.compile("hirist\\.(?:com|tech)/j/([a-z0-9-]+?)-(\\d{5,})(?![\\d-])"),
            List.of(Field.TITLE, Field.COMPANY, Field.LOCATION)) {
        @Override
        String link(Matcher m) {
            return "https://www.hirist.tech/j/" + m.group(1) + "-" + m.group(2);
        }
    },
    INDEED("Indeed", List.of("indeed.com"), true,
            Pattern.compile("indeed\\.[a-z.]+/(?:rc/clk|pagead/clk|viewjob|m/viewjob)\\S*?[?&]jk=([0-9a-f]{16})"),
            List.of(Field.TITLE, Field.COMPANY, Field.LOCATION)) {
        @Override
        String link(Matcher m) {
            return "https://in.indeed.com/viewjob?jk=" + m.group(1);
        }
    },
    GLASSDOOR("Glassdoor", List.of("glassdoor"), true,
            Pattern.compile("glassdoor\\.[a-z.]+/(?:partner/jobListing\\.htm|job-listing/)\\S*?[?&]j(?:obListingId|l)=(\\d{6,})"),
            List.of(Field.COMPANY, Field.TITLE, Field.LOCATION)) {
        @Override
        String link(Matcher m) {
            return "https://www.glassdoor.co.in/job-listing/j?jl=" + m.group(1);
        }
    },
    LINKEDIN("LinkedIn", List.of("linkedin.com"), false,
            Pattern.compile("linkedin\\.com/(?:comm/)?jobs/view/(?:[a-z0-9-]+-)?(\\d{6,})"),
            List.of(Field.TITLE, Field.COMPANY, Field.LOCATION)) {
        @Override
        String link(Matcher m) {
            return "https://www.linkedin.com/jobs/view/" + m.group(1);
        }
    },
    /** A company's own careers alert (job-alerts.company-senders), e.g. Honeywell. Read by {@link CompanyAlertParser}. */
    COMPANY("Company careers", List.of(), true, Pattern.compile("(?!)"), List.of(Field.TITLE)) {
        @Override
        String link(Matcher m) {
            return null;
        }
    },
    NAUKRI("Naukri", List.of("naukri.com"), true,
            Pattern.compile("naukri\\.com/job-listings-([a-z0-9-]+?)-(\\d{9,})(?!\\d)"),
            List.of(Field.TITLE, Field.COMPANY, Field.LOCATION)) {
        @Override
        String link(Matcher m) {
            return "https://www.naukri.com/job-listings-" + m.group(1) + "-" + m.group(2);
        }
    };

    enum Field { TITLE, COMPANY, LOCATION }

    private final String displayName;
    private final List<String> senders;
    private final boolean indiaOnly;
    private final Pattern jobLink;
    private final List<Field> order;

    AlertPlatform(String displayName, List<String> senders, boolean indiaOnly, Pattern jobLink, List<Field> order) {
        this.displayName = displayName;
        this.senders = senders;
        this.indiaOnly = indiaOnly;
        this.jobLink = jobLink;
        this.order = order;
    }

    /** The clean job page link, without tracking. */
    abstract String link(Matcher m);

    /** Last group of the link pattern is always the platform's job id. */
    String jobId(Matcher m) {
        return name().toLowerCase(Locale.ROOT) + "-" + m.group(m.groupCount());
    }

    String displayName() {
        return displayName;
    }

    /** Parts of the sender address used to find this platform's mails in Gmail. */
    List<String> senders() {
        return senders;
    }

    /** Jobs from the Indian site of the platform; saved with country IN. */
    boolean indiaOnly() {
        return indiaOnly;
    }

    Pattern jobLink() {
        return jobLink;
    }

    List<Field> order() {
        return order;
    }

    /** The platform that sent a mail, or null. */
    static AlertPlatform fromSender(String from) {
        if (from == null) return null;
        String f = from.toLowerCase(Locale.ROOT);
        for (AlertPlatform p : values()) {
            for (String s : p.senders) {
                if (f.contains(s)) return p;
            }
        }
        return null;
    }
}
