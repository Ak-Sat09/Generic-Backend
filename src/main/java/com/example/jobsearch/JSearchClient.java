package com.example.jobsearch;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * OpenWeb Ninja JSearch over plain HTTP. The key goes only in the x-api-key header and never into
 * logs or error messages.
 */
@Component
class JSearchClient implements JobSource {

    private final JobSearchProperties properties;
    private final RestClient client;

    JSearchClient(JobSearchProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.timeout());
        factory.setReadTimeout(properties.timeout());
        this.client = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public boolean configured() {
        return StringUtils.hasText(properties.apiKey());
    }

    @Override
    public JsonNode search(JobSearchProperties.Search search) {
        if (!StringUtils.hasText(properties.apiKey())) {
            throw new JobSearchException(HttpStatus.SERVICE_UNAVAILABLE, "Job search is not set up (OPENWEBNINJA_API_KEY)");
        }
        JobSearchProperties.Defaults d = properties.defaults();
        try {
            JsonNode body = client.get()
                    .uri(properties.baseUrl() + "?query={q}&country={c}&num_pages={n}&date_posted={p}"
                                    + (search.remoteOnly() ? "&work_from_home=true" : ""),
                            search.query(), d.country(), d.numPages(), d.datePosted())
                    .header("x-api-key", properties.apiKey())
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null) {
                throw new JobSearchException(HttpStatus.BAD_GATEWAY, "JSearch sent an empty answer");
            }
            return body;
        } catch (RestClientResponseException e) {
            throw new JobSearchException(HttpStatus.BAD_GATEWAY, "JSearch answered " + e.getStatusCode().value());
        } catch (RestClientException e) {
            throw new JobSearchException(HttpStatus.BAD_GATEWAY, "Could not reach JSearch: " + e.getClass().getSimpleName());
        }
    }
}
