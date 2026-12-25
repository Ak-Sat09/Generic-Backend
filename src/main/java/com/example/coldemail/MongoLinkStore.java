package com.example.coldemail;

import com.example.emailoutreach.EmailOutreachProperties;
import com.example.emailoutreach.contact.ClickLookup;
import com.mongodb.client.MongoClient;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/** Lives in the outreach database, next to email_contacts. */
@Repository
class MongoLinkStore implements LinkStore, ClickLookup {

    static final String LINKS = "email_links";
    static final String CLICKS = "email_link_clicks";

    private final MongoTemplate mongo;

    @org.springframework.beans.factory.annotation.Autowired
    MongoLinkStore(MongoClient client, EmailOutreachProperties properties) {
        this(new MongoTemplate(client, properties.database()));
    }

    MongoLinkStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void saveLink(TrackedLink l) {
        mongo.getCollection(LINKS).insertOne(new Document("_id", l.token())
                .append("email", l.email()).append("companyName", l.companyName()).append("jobId", l.jobId())
                .append("link", l.link().name()).append("target", l.target()).append("createdAt", Date.from(l.createdAt())));
    }

    @Override
    public Optional<TrackedLink> findLink(String token) {
        Document d = mongo.getCollection(LINKS).find(new Document("_id", token)).first();
        if (d == null) return Optional.empty();
        return Optional.of(new TrackedLink(d.getString("_id"), d.getString("email"), d.getString("companyName"), d.getString("jobId"),
                LinkType.valueOf(d.getString("link")), d.getString("target"), d.getDate("createdAt").toInstant()));
    }

    @Override
    public void saveClick(LinkClick c) {
        mongo.getCollection(CLICKS).insertOne(new Document("token", c.token())
                .append("email", c.email()).append("companyName", c.companyName()).append("jobId", c.jobId())
                .append("link", c.link().name()).append("clickedAt", Date.from(c.clickedAt()))
                .append("userAgent", c.userAgent()).append("suspectedBot", c.suspectedBot()));
    }

    @Override
    public Map<String, Set<String>> realClicks(Collection<String> emails) {
        Map<String, Set<String>> out = new HashMap<>();
        if (emails.isEmpty()) return out;
        List<Document> pipeline = List.of(
                new Document("$match", new Document("email", new Document("$in", new ArrayList<>(emails))).append("suspectedBot", false)),
                new Document("$group", new Document("_id", new Document("e", "$email").append("l", "$link"))));
        for (Document row : mongo.getCollection(CLICKS).aggregate(pipeline)) {
            Document id = row.get("_id", Document.class);
            out.computeIfAbsent(id.getString("e"), k -> new TreeSet<>()).add(id.getString("l"));
        }
        return out;
    }
}
