package com.example.emailoutreach.template;

import java.util.List;
import java.util.Optional;

interface TemplateStore {

    String newId();

    EmailTemplate save(EmailTemplate template);

    Optional<EmailTemplate> find(String id);

    List<EmailTemplate> findAll();
}
