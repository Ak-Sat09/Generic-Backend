package com.example.health;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * GET /health/live answers as soon as the app is running (used by the deploy check).
 * GET /health also pings MongoDB and answers 503 when the database can't be reached (used by the daily check).
 */
@RestController
class HealthController {

    private final MongoTemplate mongo;

    HealthController(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @GetMapping("/health/live")
    ResponseEntity<Map<String, Object>> live() {
        return ResponseEntity.ok(body("UP", null));
    }

    @GetMapping("/health")
    ResponseEntity<Map<String, Object>> health() {
        boolean databaseUp = pingDatabase();
        return ResponseEntity.status(databaseUp ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .body(body(databaseUp ? "UP" : "DOWN", databaseUp ? "UP" : "DOWN"));
    }

    private boolean pingDatabase() {
        try {
            Document reply = mongo.executeCommand(new Document("ping", 1));
            return reply.get("ok") instanceof Number ok && ok.doubleValue() == 1.0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static Map<String, Object> body(String status, String database) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status);
        if (database != null) {
            body.put("database", database);
        }
        body.put("time", Instant.now().toString());
        return body;
    }
}
