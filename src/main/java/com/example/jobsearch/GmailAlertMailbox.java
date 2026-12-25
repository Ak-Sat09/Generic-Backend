package com.example.jobsearch;

import com.example.emailoutreach.EmailOutreachProperties;
import jakarta.mail.Address;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Store;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.search.AndTerm;
import jakarta.mail.search.ComparisonTerm;
import jakarta.mail.search.FromStringTerm;
import jakarta.mail.search.OrTerm;
import jakarta.mail.search.ReceivedDateTerm;
import jakarta.mail.search.SearchTerm;
import org.eclipse.angus.mail.imap.IMAPFolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * Gmail over IMAP, read only, same login as the reply checker. Searches "All Mail" on the server by sender, so only
 * job alert mails are downloaded. Never marks anything as read.
 */
@Component
class GmailAlertMailbox implements AlertMailbox {

    private static final Logger log = LoggerFactory.getLogger(GmailAlertMailbox.class);
    private static final int MAX_MAILS = 200;
    private static final int MAX_DEPTH = 6;

    private final EmailOutreachProperties.Gmail gmail;

    GmailAlertMailbox(EmailOutreachProperties properties) {
        this.gmail = properties.gmail();
    }

    @Override
    public boolean configured() {
        return gmail != null && StringUtils.hasText(gmail.username()) && StringUtils.hasText(gmail.appPassword());
    }

    @Override
    public List<AlertMail> alertsSince(Instant since, List<String> senders) {
        Properties props = new Properties();
        props.put("mail.store.protocol", "imaps");
        props.put("mail.imaps.host", gmail.host());
        props.put("mail.imaps.port", String.valueOf(gmail.port()));
        props.put("mail.imaps.ssl.enable", "true");
        props.put("mail.imaps.connectiontimeout", "10000");
        props.put("mail.imaps.timeout", "60000");
        Store store = null;
        Folder folder = null;
        try {
            store = jakarta.mail.Session.getInstance(props).getStore("imaps");
            store.connect(gmail.host(), gmail.port(), gmail.username(), gmail.appPassword());
            folder = allMail(store);
            folder.open(Folder.READ_ONLY);
            SearchTerm[] from = senders.stream().map(FromStringTerm::new).toArray(SearchTerm[]::new);
            // IMAP SINCE works on whole days, so the exact time is checked below
            Message[] found = folder.search(new AndTerm(new ReceivedDateTerm(ComparisonTerm.GE, Date.from(since)), new OrTerm(from)));
            List<AlertMail> mails = new ArrayList<>();
            for (int i = found.length - 1; i >= 0 && mails.size() < MAX_MAILS; i--) {
                Message m = found[i];
                Date received = m.getReceivedDate();
                Instant at = received == null ? Instant.now() : received.toInstant();
                if (at.isBefore(since)) continue;
                try {
                    String[] body = new String[2]; // html, plain
                    readBody(m, body, 0);
                    mails.add(new AlertMail(firstAddress(m.getFrom()), m.getSubject(), at, body[0], body[1]));
                } catch (MessagingException | IOException | RuntimeException e) {
                    log.warn("Could not read a job alert mail: {}", e.getMessage());
                }
            }
            log.info("Job alerts: {} mails in Gmail since {}", mails.size(), since);
            return mails;
        } catch (MessagingException e) {
            throw new IllegalStateException("Could not read job alert mails from Gmail: " + e.getMessage(), e);
        } finally {
            try {
                if (folder != null && folder.isOpen()) folder.close(false);
                if (store != null && store.isConnected()) store.close();
            } catch (MessagingException e) {
                log.debug("Closing Gmail failed", e);
            }
        }
    }

    /** "All Mail" found by its \All flag, so it works whatever language the account uses. */
    private static Folder allMail(Store store) throws MessagingException {
        for (Folder f : store.getDefaultFolder().list("*")) {
            if (f instanceof IMAPFolder imap) {
                for (String attribute : imap.getAttributes()) {
                    if ("\\All".equalsIgnoreCase(attribute)) return f;
                }
            }
        }
        return store.getFolder("INBOX");
    }

    private static void readBody(Part part, String[] body, int depth) throws MessagingException, IOException {
        if (depth > MAX_DEPTH || Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())) return;
        if (part.isMimeType("text/html") && body[0] == null) {
            body[0] = String.valueOf(part.getContent());
        } else if (part.isMimeType("text/plain") && body[1] == null) {
            body[1] = String.valueOf(part.getContent());
        } else if (part.isMimeType("multipart/*")) {
            Multipart mp = (Multipart) part.getContent();
            for (int i = 0; i < mp.getCount(); i++) readBody(mp.getBodyPart(i), body, depth + 1);
        }
    }

    private static String firstAddress(Address[] addresses) {
        if (addresses != null) {
            for (Address a : addresses) {
                if (a instanceof InternetAddress ia && ia.getAddress() != null) return ia.getAddress().toLowerCase(Locale.ROOT);
            }
        }
        return null;
    }
}
