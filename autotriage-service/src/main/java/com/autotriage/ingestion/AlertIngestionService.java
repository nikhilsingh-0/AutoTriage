package com.autotriage.ingestion;

import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.ingestion.dto.AlertIngestionResult;
import com.autotriage.ingestion.dto.AlertItem;
import com.autotriage.ingestion.dto.AlertmanagerWebhookPayload;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service responsible for ingesting Alertmanager webhook alerts,
 * performing deduplication against active incidents, and managing
 * the incident lifecycle (firing -> DETECTED, resolved -> RESOLVED).
 *
 * Implements Architecture Section 4: Alert Ingestion & Deduplication Pipeline.
 */
@Service
public class AlertIngestionService {

    private static final Logger log = LoggerFactory.getLogger(AlertIngestionService.class);

    private static final List<String> ACTIVE_STATUSES = List.of("DETECTED", "INVESTIGATING", "DIAGNOSED");

    private final IncidentRepository incidentRepository;
    private final ApplicationEventPublisher eventPublisher;

    public AlertIngestionService(
            IncidentRepository incidentRepository,
            ApplicationEventPublisher eventPublisher) {
        this.incidentRepository = incidentRepository;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Processes an Alertmanager webhook payload containing one or more alerts.
     *
     * @param payload the incoming webhook payload
     * @return list of results for each processed alert
     */
    @Transactional
    public List<AlertIngestionResult> processWebhook(AlertmanagerWebhookPayload payload) {
        if (payload == null || payload.alerts() == null || payload.alerts().isEmpty()) {
            log.warn("event=empty_alertmanager_payload");
            return List.of(AlertIngestionResult.ignored("Webhook payload contains no alerts"));
        }

        log.info("event=alertmanager_webhook_received alert_count={} status={}",
                payload.alerts().size(), payload.status());

        List<AlertIngestionResult> results = new ArrayList<>();
        for (AlertItem alert : payload.alerts()) {
            results.add(processSingleAlert(alert));
        }

        return results;
    }

    /**
     * Processes a single alert from the webhook payload.
     */
    private AlertIngestionResult processSingleAlert(AlertItem alert) {
        String status = alert.status();

        if ("firing".equalsIgnoreCase(status)) {
            return handleFiringAlert(alert);
        } else if ("resolved".equalsIgnoreCase(status)) {
            return handleResolvedAlert(alert);
        } else {
            log.warn("event=unknown_alert_status status={} alertName={}", status, alert.alertName());
            return AlertIngestionResult.ignored("Unknown alert status: " + status);
        }
    }

    /**
     * Handles a firing alert:
     * - Check for active incident with same fingerprint (DEDUPLICATE)
     * - If found, append ALERT_REPEATED event, do NOT create new incident
     * - If not found, create new incident in DETECTED status, append ALERT_RECEIVED event
     */
    private AlertIngestionResult handleFiringAlert(AlertItem alert) {
        String fingerprint = alert.fingerprint();
        if (fingerprint == null || fingerprint.isBlank()) {
            log.warn("event=missing_fingerprint alertName={}", alert.alertName());
            return AlertIngestionResult.ignored("Alert missing fingerprint");
        }

        // Deduplication check: look for existing active incident with same fingerprint
        Optional<IncidentEntity> existing = incidentRepository
                .findFirstByAlertFingerprintAndStatusIn(fingerprint, ACTIVE_STATUSES);

        if (existing.isPresent()) {
            IncidentEntity incident = existing.get();
            incident.addEvent("ALERT_REPEATED",
                    "Duplicate alert received for " + alert.alertName()
                            + " while incident is in " + incident.getStatus() + " state");
            incidentRepository.save(incident);
            log.info("event=alert_deduplicated incidentId={} fingerprint={} alertName={}",
                    incident.getId(), fingerprint, alert.alertName());
            return AlertIngestionResult.deduplicated(incident.getId());
        }

        // New incident: create with DETECTED status
        String incidentId = generateIncidentId();
        IncidentEntity incident = new IncidentEntity(
                incidentId,
                fingerprint,
                alert.service(),
                alert.severity(),
                "DETECTED",
                alert.alertName(),
                alert.startsAt() != null ? alert.startsAt() : Instant.now()
        );
        incident.addEvent("ALERT_RECEIVED",
                "Alert " + alert.alertName() + " received from Alertmanager: " + alert.summary());
        incidentRepository.save(incident);

        log.info("event=incident_created incidentId={} fingerprint={} service={} alertName={} severity={}",
                incidentId, fingerprint, alert.service(), alert.alertName(), alert.severity());

        // Publish application event for downstream processing (Kafka producer in Phase 5)
        eventPublisher.publishEvent(new IncidentDetectedDomainEvent(
                incidentId, alert.service(), alert.alertName(), alert.severity()));

        return AlertIngestionResult.created(incidentId);
    }

    /**
     * Handles a resolved alert:
     * - Find incident by fingerprint where status != RESOLVED
     * - Transition to RESOLVED, set resolvedAt, append RESOLUTION_RECEIVED event
     */
    private AlertIngestionResult handleResolvedAlert(AlertItem alert) {
        String fingerprint = alert.fingerprint();
        if (fingerprint == null || fingerprint.isBlank()) {
            log.warn("event=missing_fingerprint_on_resolved alertName={}", alert.alertName());
            return AlertIngestionResult.ignored("Resolved alert missing fingerprint");
        }

        Optional<IncidentEntity> existing = incidentRepository
                .findFirstByAlertFingerprintAndStatusNot(fingerprint, "RESOLVED");

        if (existing.isEmpty()) {
            log.info("event=resolved_no_active_incident fingerprint={} alertName={}",
                    fingerprint, alert.alertName());
            return AlertIngestionResult.ignored(
                    "No active incident found for fingerprint: " + fingerprint);
        }

        IncidentEntity incident = existing.get();
        incident.setStatus("RESOLVED");
        incident.setResolvedAt(Instant.now());
        incident.addEvent("RESOLUTION_RECEIVED",
                "Alert " + alert.alertName() + " resolved by Alertmanager");
        incidentRepository.save(incident);

        log.info("event=incident_resolved incidentId={} fingerprint={} alertName={}",
                incident.getId(), fingerprint, alert.alertName());

        return AlertIngestionResult.resolved(incident.getId());
    }

    /**
     * Generates a short incident ID in the format AT-XXXXXXXX.
     */
    private String generateIncidentId() {
        return "AT-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /**
     * Domain event published when a new incident is detected.
     * Will be consumed by KafkaEventProducer in Phase 5.
     */
    public record IncidentDetectedDomainEvent(
            String incidentId,
            String service,
            String alertName,
            String severity
    ) {}
}
