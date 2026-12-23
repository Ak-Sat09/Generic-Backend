package com.example.jobsearch;

import com.mongodb.client.MongoClient;
import org.bson.Document;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

/**
 * One document per month in {@code job_search.request_usage}:
 * {@code { _id: "2026-12", total: 31, days: { "23": 6, "24": 7 } }}.
 * Counting is one conditional upsert, so two runs at the same time can never pass the limit.
 */
@Repository
class MongoUsageStore implements UsageStore {

    static final String COLLECTION = "request_usage";

    private final MongoTemplate mongo;

    @org.springframework.beans.factory.annotation.Autowired
    MongoUsageStore(MongoClient client, JobSearchProperties properties) {
        this.mongo = new MongoTemplate(client, properties.database());
    }

    @Override
    public boolean tryCount(String month, String day, int dailyLimit, int monthlyLimit) {
        Query underLimits = Query.query(Criteria.where("_id").is(month)
                .and("total").lt(monthlyLimit)
                .and("days." + day).not().gte(dailyLimit));
        try {
            // matches only while both counts are below their limits; otherwise the upsert tries to
            // insert a second document with the same _id and fails, which means "limit reached"
            mongo.upsert(underLimits, new Update().inc("total", 1).inc("days." + day, 1), COLLECTION);
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    @Override
    public long[] used(String month, String day) {
        Document doc = mongo.findById(month, Document.class, COLLECTION);
        if (doc == null) return new long[]{0, 0};
        Document days = doc.get("days", Document.class);
        Number today = days == null ? null : (Number) days.get(day);
        Number total = (Number) doc.get("total");
        return new long[]{today == null ? 0 : today.longValue(), total == null ? 0 : total.longValue()};
    }
}
