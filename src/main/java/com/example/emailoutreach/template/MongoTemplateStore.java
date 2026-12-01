package com.example.emailoutreach.template;

import com.example.emailoutreach.EmailOutreachProperties;
import com.mongodb.client.MongoClient;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** {@code email_templates} in the outreach database (email_outreach), next to email_contacts. */
@Component
class MongoTemplateStore implements TemplateStore {

    static final String COLLECTION = "email_templates";

    private final MongoTemplate mongo;

    MongoTemplateStore(MongoClient client, EmailOutreachProperties properties) {
        this.mongo = new MongoTemplate(client, properties.database());
    }

    @Override
    public String newId() {
        return new ObjectId().toHexString();
    }

    @Override
    public EmailTemplate save(EmailTemplate template) {
        return mongo.save(template, COLLECTION);
    }

    @Override
    public Optional<EmailTemplate> find(String id) {
        return Optional.ofNullable(mongo.findById(id, EmailTemplate.class, COLLECTION));
    }

    @Override
    public List<EmailTemplate> findAll() {
        return mongo.find(new Query().with(Sort.by(Sort.Direction.DESC, "updatedAt")), EmailTemplate.class, COLLECTION);
    }
}
