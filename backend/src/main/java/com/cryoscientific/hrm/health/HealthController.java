package com.cryoscientific.hrm.health;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class HealthController {

    private final MongoTemplate mongoTemplate;

    // Constructor injection: Spring automatically provides the MongoTemplate bean
    public HealthController(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("app", "CryoHRM");
        response.put("status", "UP");

        try {
            Document result = mongoTemplate.executeCommand(new Document("ping", 1));
            boolean ok = result.get("ok") instanceof Number n && n.doubleValue() == 1.0;
            response.put("database", ok ? "UP" : "DOWN");
            return ok ? ResponseEntity.ok(response) : ResponseEntity.status(503).body(response);
        } catch (Exception ex) {
            response.put("database", "DOWN");
            response.put("error", ex.getMessage());
            return ResponseEntity.status(503).body(response);
        }
    }
}
