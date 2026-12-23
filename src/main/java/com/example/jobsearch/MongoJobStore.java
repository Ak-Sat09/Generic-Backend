package com.example.jobsearch;

import com.mongodb.client.MongoClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Jobs live in their own database (job_search by default), on the shared Mongo client. */
@Repository
class MongoJobStore implements JobStore {

    private static final Logger log = LoggerFactory.getLogger(MongoJobStore.class);

    private final MongoTemplate mongo;
    private volatile boolean indexesReady;

    @org.springframework.beans.factory.annotation.Autowired
    MongoJobStore(MongoClient client, JobSearchProperties properties) {
        this(new MongoTemplate(client, properties.database()));
    }

    MongoJobStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public boolean insertIfAbsent(Job job) {
        ensureIndexes();
        try {
            mongo.insert(job);
            return true;
        } catch (DuplicateKeyException e) {
            return false; // already saved: keep it exactly as it is (your status stays)
        }
    }

    @Override
    public Page find(Filter f, int page, int size) {
        List<Criteria> all = new ArrayList<>();
        if (f.status() != null) all.add(Criteria.where("status").is(f.status()));
        if (f.city() != null && !f.city().isBlank()) {
            all.add(Criteria.where("location").regex(Pattern.compile(Pattern.quote(f.city().trim()), Pattern.CASE_INSENSITIVE)));
        }
        if (f.maxExperience() != null) {
            all.add(new Criteria().orOperator(
                    Criteria.where("minExperience").is(null),
                    Criteria.where("minExperience").lte(f.maxExperience())));
        }
        if (Boolean.TRUE.equals(f.hasEmail())) all.add(Criteria.where("emails.0").exists(true));
        if (Boolean.FALSE.equals(f.hasEmail())) all.add(Criteria.where("emails.0").exists(false));

        Query query = all.isEmpty() ? new Query() : new Query(new Criteria().andOperator(all));
        long total = mongo.count(query, Job.class);
        query.with(Sort.by(Sort.Order.desc("postedAt"), Sort.Order.desc("savedAt"))).skip((long) page * size).limit(size);
        return new Page(mongo.find(query, Job.class), total);
    }

    @Override
    public Optional<Job> setStatus(String id, JobStatus status, Instant now) {
        Job updated = mongo.findAndModify(Query.query(Criteria.where("_id").is(id)),
                new Update().set("status", status).set("statusChangedAt", now),
                FindAndModifyOptions.options().returnNew(true), Job.class);
        return Optional.ofNullable(updated);
    }

    /** Created on first save, not at startup, so the app starts even if the database is slow. */
    private void ensureIndexes() {
        if (indexesReady) return;
        try {
            var ops = mongo.indexOps(Job.class);
            ops.ensureIndex(new Index().on("status", Sort.Direction.ASC).named("status"));
            ops.ensureIndex(new Index().on("postedAt", Sort.Direction.DESC).named("postedAt"));
            indexesReady = true;
        } catch (RuntimeException e) {
            log.warn("Could not create job indexes yet: {}", e.getMessage());
        }
    }
}
