package com.autotriage.ingestion;

import com.autotriage.ingestion.dto.AlertIngestionResult;
import com.autotriage.ingestion.dto.AlertmanagerWebhookPayload;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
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
        int alertCount = payload.alerts() != null ? payload.alerts().size() : 0;
        log.info("event=webhook_received status={} alertCount={} receiver={}",
                payload.status(), alertCount, payload.receiver());

        List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);

        // Determine HTTP status based on payload-level status
        // firing → 202 Accepted (new incident or dedup)
        // resolved → 200 OK
        HttpStatus httpStatus = "resolved".equalsIgnoreCase(payload.status())
                ? HttpStatus.OK
                : HttpStatus.ACCEPTED;

        String actionsSummary = results.stream()
                .map(r -> r.action() + (r.incidentId() != null ? ":" + r.incidentId() : ""))
                .filter(Objects::nonNull)
                .collect(Collectors.joining(","));
        log.info("event=webhook_processed webhookStatus={} httpStatus={} alertCount={} outcomes=[{}]",
                payload.status(), httpStatus.value(), alertCount, actionsSummary);

        return ResponseEntity.status(httpStatus).body(results);
    }
}
