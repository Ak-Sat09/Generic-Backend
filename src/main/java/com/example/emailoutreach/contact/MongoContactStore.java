package com.example.emailoutreach.contact;

import com.example.emailoutreach.EmailOutreachProperties;
import com.mongodb.bulk.BulkWriteResult;
import com.mongodb.client.MongoClient;
import org.bson.Document;
import org.springframework.data.mongodb.core.BulkOperations;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * email_contacts lives in the outreach database (email_outreach by default), so this uses its own
 * MongoTemplate on the shared client, like the reply sync does.
 */
@Repository
class MongoContactStore implements ContactStore {

    static final String COLLECTION = "email_contacts";
    /** Name of the Atlas Search index on companyName (see README for its definition). */
    static final String SEARCH_INDEX = "company_search";

    private final MongoTemplate mongo;

    @org.springframework.beans.factory.annotation.Autowired
    MongoContactStore(MongoClient client, EmailOutreachProperties properties) {
        this(new MongoTemplate(client, properties.database()));
    }

    MongoContactStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public Map<String, EmailContact> findByEmails(Collection<String> emails) {
        Map<String, EmailContact> result = new HashMap<>();
        if (emails.isEmpty()) {
            return result;
        }
        for (EmailContact contact : mongo.find(Query.query(Criteria.where("email").in(emails)), EmailContact.class)) {
            result.put(contact.getEmail(), contact);
        }
        return result;
    }

    @Override
    public long countSentSince(Instant since) {
        return mongo.count(Query.query(Criteria.where("lastSentAt").gte(since)), EmailContact.class);
    }

    @Override
    public Activity activitySince(Instant since) {
        java.util.Date from = java.util.Date.from(since);
        List<Document> pipeline = List.of(
                new Document("$match", new Document("lastSentAt", new Document("$gte", from))),
                new Document("$group", new Document("_id", null)
                        .append("sent", new Document("$sum", 1))
                        .append("failed", new Document("$sum", new Document("$cond",
                                List.of(new Document("$eq", List.of("$status", ContactStatus.FAILED.name())), 1, 0))))
                        .append("companies", new Document("$addToSet", "$companyName"))));
        long sent = 0;
        long failed = 0;
        long companies = 0;
        Document row = mongo.getCollection(COLLECTION).aggregate(pipeline).first();
        if (row != null) {
            sent = ((Number) row.get("sent")).longValue();
            failed = ((Number) row.get("failed")).longValue();
            companies = row.getList("companies", Object.class).stream()
                    .filter(c -> c instanceof String s && !s.isBlank()).count();
        }
        long replied = mongo.getCollection(COLLECTION).countDocuments(new Document("respondedAt", new Document("$gte", from)));
        return new Activity(sent, sent - failed, failed, replied, companies);
    }

    @Override
    public List<EmailContact> contactsSince(Instant since, ActivityGroup group, int limit) {
        Criteria criteria = switch (group) {
            case SENT -> Criteria.where("lastSentAt").gte(since);
            case DELIVERED -> Criteria.where("lastSentAt").gte(since).and("status").ne(ContactStatus.FAILED);
            case FAILED -> Criteria.where("lastSentAt").gte(since).and("status").is(ContactStatus.FAILED);
            case REPLIED -> Criteria.where("respondedAt").gte(since);
        };
        String newest = group == ActivityGroup.REPLIED ? "respondedAt" : "lastSentAt";
        Query query = Query.query(criteria)
                .with(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, newest))
                .limit(limit);
        return mongo.find(query, EmailContact.class);
    }

    @Override
    public List<EmailContact> contactsOfCompany(String companyName, int limit) {
        Query query = Query.query(Criteria.where("companyName").is(companyName))
                .with(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Order.desc("lastSentAt")))
                .limit(limit);
        return mongo.find(query, EmailContact.class);
    }

    @Override
    public List<CompanyActivity> companiesSince(Instant since, int limit) {
        List<Document> pipeline = List.of(
                new Document("$match", new Document("lastSentAt", new Document("$gte", java.util.Date.from(since)))
                        .append("companyName", new Document("$nin", java.util.Arrays.asList(null, "")))),
                new Document("$group", new Document("_id", "$companyName").append("people", new Document("$sum", 1))),
                new Document("$sort", new Document("people", -1).append("_id", 1)),
                new Document("$limit", limit));
        List<CompanyActivity> result = new ArrayList<>();
        for (Document row : mongo.getCollection(COLLECTION).aggregate(pipeline)) {
            result.add(new CompanyActivity(row.getString("_id"), ((Number) row.get("people")).longValue()));
        }
        return result;
    }

    @Override
    public List<CompanyCounts> companyCounts(Collection<String> companyNames) {
        Document match = new Document("companyName", companyNames == null
                ? new Document("$nin", java.util.Arrays.asList(null, ""))
                : new Document("$in", new ArrayList<>(companyNames)));
        List<Document> pipeline = List.of(
                new Document("$match", match),
                new Document("$group", new Document("_id", new Document("c", "$companyName").append("s", "$status"))
                        .append("n", new Document("$sum", 1))));

        Map<String, Map<String, Long>> byCompany = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Document row : mongo.getCollection(COLLECTION).aggregate(pipeline)) {
            Document id = row.get("_id", Document.class);
            String company = id.getString("c");
            Object status = id.get("s");
            byCompany.computeIfAbsent(company, k -> emptyStatuses())
                    .merge(status == null ? "UNKNOWN" : status.toString(), ((Number) row.get("n")).longValue(), Long::sum);
        }
        List<CompanyCounts> result = new ArrayList<>(byCompany.size());
        byCompany.forEach((company, statuses) -> result.add(new CompanyCounts(company,
                statuses.values().stream().mapToLong(Long::longValue).sum(), statuses, null)));
        return result;
    }

    @Override
    public List<String> companyNames() {
        List<String> names = new ArrayList<>();
        mongo.getCollection(COLLECTION).distinct("companyName", String.class).forEach(n -> {
            if (n != null && !n.isBlank()) names.add(n);
        });
        return names;
    }

    @Override
    public Map<String, Double> searchCompanyNames(String query, int limit) {
        Document fuzzy = new Document("maxEdits", query.length() >= 5 ? 2 : 1).append("prefixLength", 1);
        Document search = new Document("index", SEARCH_INDEX).append("compound", new Document()
                .append("should", List.of(
                        new Document("autocomplete", new Document("query", query).append("path", "companyName").append("fuzzy", fuzzy)),
                        new Document("text", new Document("query", query).append("path", "companyName").append("fuzzy", fuzzy))))
                .append("minimumShouldMatch", 1));
        List<Document> pipeline = List.of(
                new Document("$search", search),
                new Document("$project", new Document("companyName", 1).append("score", new Document("$meta", "searchScore"))),
                new Document("$group", new Document("_id", "$companyName").append("score", new Document("$max", "$score"))),
                new Document("$sort", new Document("score", -1)),
                new Document("$limit", limit));

        Map<String, Double> scores = new LinkedHashMap<>();
        for (Document row : mongo.getCollection(COLLECTION).aggregate(pipeline)) {
            if (row.get("_id") instanceof String name && !name.isBlank()) {
                scores.put(name, ((Number) row.get("score")).doubleValue());
            }
        }
        return scores;
    }

    @Override
    public void markSent(String email, String companyName, Instant now) {
        Update update = new Update()
                .inc("sentCount", 1)
                .max("lastSentAt", now)
                .set("updatedAt", now)
                .setOnInsert("status", ContactStatus.SENT)
                .setOnInsert("createdAt", now);
        if (companyName != null && !companyName.isBlank()) {
            update.set("companyName", companyName);
        }
        mongo.upsert(byEmail(email), update, EmailContact.class);
        // a new attempt replaces an old failure; a reply is never undone
        mongo.updateFirst(Query.query(Criteria.where("email").is(email).and("status").is(ContactStatus.FAILED)),
                new Update().set("status", ContactStatus.SENT).unset("failReason").unset("failCode").unset("failedAt"),
                EmailContact.class);
    }

    @Override
    public BatchResult applySentBatch(Map<String, SentAggregate> batch, Instant now) {
        if (batch.isEmpty()) {
            return new BatchResult(0, 0);
        }
        BulkOperations bulk = mongo.bulkOps(BulkOperations.BulkMode.UNORDERED, EmailContact.class);
        for (Map.Entry<String, SentAggregate> entry : batch.entrySet()) {
            SentAggregate aggregate = entry.getValue();
            Update update = new Update()
                    .inc("sentCount", aggregate.count())
                    .set("updatedAt", now)
                    .setOnInsert("status", ContactStatus.SENT)
                    .setOnInsert("companyName", aggregate.companyName())
                    .setOnInsert("createdAt", now);
            if (aggregate.lastSentAt() != null) {
                update.max("lastSentAt", aggregate.lastSentAt());
            }
            bulk.upsert(byEmail(entry.getKey()), update);
        }
        BulkWriteResult result = bulk.execute();
        int created = result.getUpserts().size();

        // Only an old-style FAILED (send error, no delivery report) is proven wrong by Sent history.
        // A FAILED from a delivery report (failedAt set) means the mail went out and bounced, so it stays.
        mongo.updateMulti(
                Query.query(Criteria.where("email").in(batch.keySet())
                        .and("status").is(ContactStatus.FAILED)
                        .and("failedAt").exists(false)),
                new Update().set("status", ContactStatus.SENT).unset("failReason").unset("failCode"),
                EmailContact.class);

        return new BatchResult(created, batch.size() - created);
    }

    @Override
    public int markReplies(Map<String, Instant> repliedAtByEmail, Instant now) {
        if (repliedAtByEmail.isEmpty()) {
            return 0;
        }
        BulkOperations bulk = mongo.bulkOps(BulkOperations.BulkMode.UNORDERED, EmailContact.class);
        for (Map.Entry<String, Instant> entry : repliedAtByEmail.entrySet()) {
            bulk.updateOne(byEmail(entry.getKey()), new Update()
                    .set("status", ContactStatus.RESPONDED)
                    .set("updatedAt", now)
                    .min("respondedAt", entry.getValue())
                    .unset("failReason").unset("failCode").unset("failedAt"));
        }
        return bulk.execute().getMatchedCount();
    }

    /** Every known status with 0, so each company row has the same columns. */
    static Map<String, Long> emptyStatuses() {
        Map<String, Long> statuses = new LinkedHashMap<>();
        for (ContactStatus status : ContactStatus.values()) {
            statuses.put(status.name(), 0L);
        }
        return statuses;
    }

    private static Query byEmail(String email) {
        return Query.query(Criteria.where("email").is(email));
    }
}
