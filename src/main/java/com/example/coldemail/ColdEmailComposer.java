package com.example.coldemail;

import com.example.jobsearch.Job;
import com.example.jobsearch.JobFit;
import com.example.userservice.notify.EmailTemplates;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * Builds the cold email for one job and one person. MATCH jobs get the "exact match" email; every other
 * job gets the "any junior roles?" email. Both have an HTML and a plain-text version.
 */
@Component
class ColdEmailComposer {

    enum Template { MATCH, ASK }

    private final ColdEmailProperties properties;
    private final LinkTracker links;

    ColdEmailComposer(ColdEmailProperties properties, LinkTracker links) {
        this.properties = properties;
        this.links = links;
    }

    static Template templateFor(Job job) {
        return job.getFit() == JobFit.MATCH ? Template.MATCH : Template.ASK;
    }

    /** @param track false for a dry run: no links are saved and the real URLs are shown */
    Email compose(Job job, String to, String senderEmail, boolean track) {
        Template template = templateFor(job);
        String company = StringUtils.hasText(job.getCompanyName()) ? job.getCompanyName().trim() : "your company";
        String title = TitleCleaner.clean(job.getTitle());
        String jobId = job.getId();

        Map<String, String> v = new HashMap<>();
        v.put("greeting", Greeting.forEmail(to));
        v.put("shortTitle", title);
        v.put("companyName", company);
        v.put("jobLink", job.getApplyLink() == null ? "" : job.getApplyLink());
        v.put("chronicleLink", links.trackedUrl(LinkType.CHRONICLE, to, company, jobId, track));
        v.put("couponLink", links.trackedUrl(LinkType.COUPON, to, company, jobId, track));
        v.put("resumeLink", links.trackedUrl(LinkType.RESUME, to, company, jobId, track));
        v.put("linkedinLink", links.trackedUrl(LinkType.LINKEDIN, to, company, jobId, track));
        v.put("githubLink", links.trackedUrl(LinkType.GITHUB, to, company, jobId, track));
        v.put("senderName", properties.senderName());
        v.put("contactLine", contactLine(senderEmail));

        String subject = template == Template.MATCH
                ? "Java Backend Developer for the " + title + " role at " + company
                : "Junior backend roles at " + company + "?";
        String html = EmailTemplates.render(template == Template.MATCH ? "cold-match" : "cold-ask", v);
        return new Email(to, subject, text(template, v), html, template);
    }

    private String contactLine(String senderEmail) {
        String email = StringUtils.hasText(properties.contactEmail()) ? properties.contactEmail() : senderEmail;
        String phone = properties.phone();
        if (StringUtils.hasText(phone) && StringUtils.hasText(email)) return phone.trim() + " | " + email;
        return StringUtils.hasText(phone) ? phone.trim() : (email == null ? "" : email);
    }

    private static String text(Template t, Map<String, String> v) {
        StringBuilder s = new StringBuilder();
        s.append(v.get("greeting")).append("\n\n");
        if (t == Template.MATCH) {
            s.append("I came across the ").append(v.get("shortTitle")).append(" opening at ").append(v.get("companyName"))
                    .append(" and would love to be considered.\n\n")
                    .append("I'm a Backend Developer with nearly 1 year of experience at Times Internet, building production APIs in Java and Spring Boot with Kafka, Redis, MySQL and MongoDB.\n")
                    .append("- Cut the User Feed API to 90 ms on 9 TB+ data (indexing, caching, query tuning)\n")
                    .append("- Built cron jobs updating 10M+ records, and retry logic for failed mailers\n")
                    .append("- Best Performer of the Month twice | 600+ LeetCode problems\n\n")
                    .append("Projects I built and deployed:\n")
                    .append("- Chronicle (live): blog platform with real-time collaborative editing and JWT auth\n  ").append(v.get("chronicleLink")).append("\n")
                    .append("- Coupon Marketplace (live): WebSocket chat and Razorpay payments\n  ").append(v.get("couponLink")).append("\n\n")
                    .append("Resume: ").append(v.get("resumeLink")).append("\n")
                    .append("LinkedIn: ").append(v.get("linkedinLink")).append("\n")
                    .append("GitHub: ").append(v.get("githubLink")).append("\n")
                    .append("Job link: ").append(v.get("jobLink")).append("\n\n")
                    .append("Would you be open to a quick chat?\n\n");
        } else {
            s.append("I saw the ").append(v.get("shortTitle")).append(" opening at ").append(v.get("companyName"))
                    .append(". It asks for more experience than I have, so I wanted to ask: is your team hiring for any junior Java backend roles, now or soon?\n\n")
                    .append("I'm a Backend Developer with nearly 1 year of experience at Times Internet (Java, Spring Boot, Kafka, Redis, MongoDB). I cut a key API to 90 ms on 9 TB+ data, was named Best Performer of the Month twice, and have solved 600+ LeetCode problems.\n\n")
                    .append("Projects:\n- Chronicle (live): ").append(v.get("chronicleLink")).append("\n")
                    .append("- Coupon Marketplace (live): ").append(v.get("couponLink")).append("\n\n")
                    .append("Resume: ").append(v.get("resumeLink")).append("\n")
                    .append("LinkedIn: ").append(v.get("linkedinLink")).append("\n")
                    .append("GitHub: ").append(v.get("githubLink")).append("\n\n")
                    .append("Even a pointer to the right person would help a lot.\n\n");
        }
        s.append("Thanks,\n").append(v.get("senderName")).append("\n").append(v.get("contactLine")).append("\n");
        return s.toString();
    }

    record Email(String to, String subject, String text, String html, Template template) {
    }
}
