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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

/**
 * Gmail over IMAP, read only, same login as the reply checker. Searches All Mail, Spam and Bin on the server by
 * sender, so only job alert mails are downloaded. Never marks anything as read, moves or deletes anything.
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
        try {
            store = jakarta.mail.Session.getInstance(props).getStore("imaps");
            store.connect(gmail.host(), gmail.port(), gmail.username(), gmail.appPassword());
            SearchTerm[] from = senders.stream().map(FromStringTerm::new).toArray(SearchTerm[]::new);
            // IMAP SINCE works on whole days, so the exact time is checked below
            SearchTerm term = new AndTerm(new ReceivedDateTerm(ComparisonTerm.GE, Date.from(since)), new OrTerm(from));
            List<AlertMail> mails = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (Folder folder : folders(store)) {
                if (mails.size() >= MAX_MAILS) break;
                int before = mails.size();
                try {
                    folder.open(Folder.READ_ONLY);
                    Message[] found = folder.search(term);
                    for (int i = found.length - 1; i >= 0 && mails.size() < MAX_MAILS; i--) {
                        read(found[i], since, seen).ifPresent(mails::add);
                    }
                } catch (MessagingException e) {
                    log.warn("Job alerts: could not read Gmail folder {}: {}", folder.getFullName(), e.getMessage());
                } finally {
                    close(folder);
                }
                log.info("Job alerts: {} mails in {} since {}", mails.size() - before, folder.getFullName(), since);
            }
            return mails;
        } catch (MessagingException e) {
            throw new IllegalStateException("Could not read job alert mails from Gmail: " + e.getMessage(), e);
        } finally {
            try {
                if (store != null && store.isConnected()) store.close();
            } catch (MessagingException e) {
                log.debug("Closing Gmail failed", e);
            }
        }
    }

    private static java.util.Optional<AlertMail> read(Message m, Instant since, Set<String> seen) {
        try {
            Date received = m.getReceivedDate();
            Instant at = received == null ? Instant.now() : received.toInstant();
            if (at.isBefore(since)) return java.util.Optional.empty();
            String[] ids = m.getHeader("Message-ID");
            if (ids != null && ids.length > 0 && !seen.add(ids[0])) return java.util.Optional.empty(); // same mail in two folders
            String[] body = new String[2]; // html, plain
            readBody(m, body, 0);
            return java.util.Optional.of(new AlertMail(firstAddress(m.getFrom()), m.getSubject(), at, body[0], body[1]));
        } catch (MessagingException | IOException | RuntimeException e) {
            log.warn("Could not read a job alert mail: {}", e.getMessage());
            return java.util.Optional.empty();
        }
    }

    private static void close(Folder folder) {
        try {
            if (folder.isOpen()) folder.close(false);
        } catch (MessagingException e) {
            log.debug("Closing a Gmail folder failed", e);
        }
    }

    /**
     * All Mail (inbox, tabs, labels, archive), Spam and Bin, found by their IMAP flags (\All, \Junk, \Trash) so it
     * works whatever language the account uses. Gmail keeps Spam and Bin out of All Mail, so all three are read.
     */
    static List<Folder> folders(Store store) throws MessagingException {
        Folder all = null;
        Folder spam = null;
        Folder bin = null;
        for (Folder f : store.getDefaultFolder().list("*")) {
            if (f instanceof IMAPFolder imap) {
                for (String attribute : imap.getAttributes()) {
                    if ("\\All".equalsIgnoreCase(attribute)) all = f;
                    else if ("\\Junk".equalsIgnoreCase(attribute)) spam = f;
                    else if ("\\Trash".equalsIgnoreCase(attribute)) bin = f;
                }
            }
        }
        List<Folder> folders = new ArrayList<>();
        folders.add(all != null ? all : store.getFolder("INBOX"));
        if (spam != null) folders.add(spam);
        if (bin != null) folders.add(bin);
        return folders;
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
