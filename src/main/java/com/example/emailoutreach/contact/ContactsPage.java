package com.example.emailoutreach.contact;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Serves the company search page (static/contacts/index.html) at /contacts. */
@Configuration
class ContactsPage implements WebMvcConfigurer {

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/contacts").setViewName("forward:/contacts/index.html");
        registry.addViewController("/contacts/").setViewName("forward:/contacts/index.html");
    }
}
