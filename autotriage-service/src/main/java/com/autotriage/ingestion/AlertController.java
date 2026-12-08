package com.autotriage.ingestion;

import com.autotriage.ingestion.dto.AlertIngestionResult;
import com.autotriage.ingestion.dto.AlertmanagerWebhookPayload;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Alertmanager webhook receiver.
 * <p>
 * Endpoint: POST /api/v1/alerts
 * <p>
 * Returns HTTP 202 Accepted for firing alerts (new or deduplicated),
 * HTTP 200 OK for resolved alerts.
 */
@RestController
@RequestMapping("/api/v1/alerts")
public class AlertController {

    private static final Logger log = LoggerFactory.getLogger(AlertController.class);

    private final AlertIngestionService alertIngestionService;

    public AlertController(AlertIngestionService alertIngestionService) {
        this.alertIngestionService = alertIngestionService;
    }

    @PostMapping
    public ResponseEntity<List<AlertIngestionResult>> receiveAlerts(
            @RequestBody AlertmanagerWebhookPayload payload) {
        log.info("event=webhook_received status={} alertCount={}",
                payload.status(),
                payload.alerts() != null ? payload.alerts().size() : 0);

        List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);

        // Determine HTTP status based on payload-level status
        // firing → 202 Accepted (new incident or dedup)
        // resolved → 200 OK
        HttpStatus httpStatus = "resolved".equalsIgnoreCase(payload.status())
                ? HttpStatus.OK
                : HttpStatus.ACCEPTED;

        return ResponseEntity.status(httpStatus).body(results);
    }
}
