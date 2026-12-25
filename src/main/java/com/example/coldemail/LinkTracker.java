package com.example.coldemail;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * One short link per email and per link, e.g. https://chronicle09.vercel.app/r/pK3x9QmT2a for the Coupon
 * project. A click is saved, then the visitor goes to the real page. Clicks within the first minutes after
 * sending, or from link scanners, are marked suspectedBot.
 */
@Component
class LinkTracker {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    static final Pattern TOKEN = Pattern.compile("[cprlg][A-Za-z0-9]{9}");
    private static final Pattern BOT_AGENT = Pattern.compile("bot|crawl|spider|preview|scan|safelink|barracuda|proofpoint|mimecast"
            + "|python|curl|wget|java/|go-http|headless|phantom|okhttp|apache-httpclient|microsoft office|outlook-ios-linkpreview");

    private final LinkStore store;
    private final ColdEmailProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @org.springframework.beans.factory.annotation.Autowired
    LinkTracker(LinkStore store, ColdEmailProperties properties) {
        this(store, properties, Clock.systemUTC());
    }

    LinkTracker(LinkStore store, ColdEmailProperties properties, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.clock = clock;
    }

    /** A new tracked URL for this person and link. With {@code save} false (dry run) the real URL is returned instead. */
    String trackedUrl(LinkType type, String email, String company, String jobId, boolean save) {
        String target = type.target(properties.links());
        if (!save) return target;
        String token = type.prefix() + randomPart();
        store.saveLink(new LinkStore.TrackedLink(token, email, company, jobId, type, target, clock.instant()));
        return properties.trackBaseUrl() + token;
    }

    /** Saves the click. @return where to send the visitor, or empty for an unknown token */
    Optional<String> click(String token, String userAgent) {
        if (token == null || !TOKEN.matcher(token).matches()) return Optional.empty();
        Optional<LinkStore.TrackedLink> link = store.findLink(token);
        if (link.isEmpty()) return Optional.empty();
        LinkStore.TrackedLink l = link.get();
        Instant now = clock.instant();
        String agent = userAgent == null ? "" : userAgent.substring(0, Math.min(userAgent.length(), 300));
        boolean bot = now.isBefore(l.createdAt().plus(properties.botWindow()))
                || agent.isBlank() || BOT_AGENT.matcher(agent.toLowerCase(Locale.ROOT)).find();
        store.saveClick(new LinkStore.LinkClick(token, l.email(), l.companyName(), l.jobId(), l.link(), now, agent, bot));
        return Optional.ofNullable(l.target());
    }

    private String randomPart() {
        StringBuilder sb = new StringBuilder(9);
        for (int i = 0; i < 9; i++) sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        return sb.toString();
    }
}
