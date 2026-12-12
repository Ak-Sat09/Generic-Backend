package com.example.health;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HealthControllerTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final HealthController controller = new HealthController(mongo);

    @Test
    void liveNeverTouchesTheDatabase() {
        assertThat(controller.live().getStatusCode().value()).isEqualTo(200);
        assertThat(controller.live().getBody()).containsEntry("status", "UP");
    }

    @Test
    void upWhenTheDatabaseAnswers() {
        when(mongo.executeCommand(any(Document.class))).thenReturn(new Document("ok", 1.0));

        assertThat(controller.health().getStatusCode().value()).isEqualTo(200);
        assertThat(controller.health().getBody()).containsEntry("database", "UP");
    }

    @Test
    void downWhenTheDatabaseFails() {
        when(mongo.executeCommand(any(Document.class))).thenThrow(new RuntimeException("timeout"));

        assertThat(controller.health().getStatusCode().value()).isEqualTo(503);
        assertThat(controller.health().getBody()).containsEntry("status", "DOWN");
    }
}
