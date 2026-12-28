package com.footballstats.mailer.web;

import com.footballstats.mailer.service.NotificationProcessingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.RequestHeader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

@RestController
@RequestMapping("/internal/notifications")
public class InternalNotificationController {

    private final NotificationProcessingService notificationProcessingService;

    private final String token;

    public InternalNotificationController(NotificationProcessingService notificationProcessingService,
                                          @Value("${MAILER_INTERNAL_TOKEN:}") String token) {
        this.token = token;
        this.notificationProcessingService = notificationProcessingService;
    }

    @PostMapping("/process")
    public ResponseEntity<Map<String, Object>> processQueueNow(
        @RequestHeader(value = "X-Internal-Token", defaultValue = "") String supplied
    ) {
        if (token.isBlank() || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(403).build();
        }
        int processedCount = notificationProcessingService.processPendingEvents();
        return ResponseEntity.accepted().body(Map.of(
            "accepted", true,
            "processedCount", processedCount
        ));
    }
}