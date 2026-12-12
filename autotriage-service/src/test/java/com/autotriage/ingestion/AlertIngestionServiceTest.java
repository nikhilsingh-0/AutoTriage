package com.autotriage.ingestion;

import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.IncidentEventEntity;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.ingestion.dto.AlertIngestionResult;
import com.autotriage.ingestion.dto.AlertItem;
import com.autotriage.ingestion.dto.AlertmanagerWebhookPayload;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AlertIngestionServiceTest {

    @Mock
    private IncidentRepository incidentRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private AlertIngestionService alertIngestionService;

    @BeforeEach
    void setUp() {
        alertIngestionService = new AlertIngestionService(incidentRepository, eventPublisher);
    }

    private AlertmanagerWebhookPayload createPayload(String status, String fingerprint,
                                                      String alertName, String service, String severity) {
        AlertItem alert = new AlertItem(
                status,
                Map.of("alertname", alertName, "service", service, "severity", severity),
                Map.of("summary", "Test: " + alertName, "description", "Detailed description"),
                Instant.now(), null, "http://prometheus:9090", fingerprint
        );
        return new AlertmanagerWebhookPayload(
                "4", "group-key", status, "autotriage-webhook",
                Map.of("alertname", alertName),
                Map.of("alertname", alertName, "service", service),
                Map.of("summary", "Summary"),
                "http://alertmanager:9093",
                List.of(alert)
        );
    }

    @Nested
    @DisplayName("Firing Alerts")
    class FiringTests {

        @Test
        @DisplayName("New firing alert creates DETECTED incident with ALERT_RECEIVED event and publishes domain event")
        void newFiringAlertCreatesIncident() {
            when(incidentRepository.findFirstByAlertFingerprintAndStatusIn(eq("fp-001"), anyCollection()))
                    .thenReturn(Optional.empty());

            AlertmanagerWebhookPayload payload = createPayload(
                    "firing", "fp-001", "HighHttpErrorRate", "payment-service", "critical");

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);

            assertEquals(1, results.size());
            AlertIngestionResult res = results.get(0);
            assertEquals("CREATED", res.action());
            assertTrue(res.incidentId().startsWith("AT-"));

            ArgumentCaptor<IncidentEntity> entityCaptor = ArgumentCaptor.forClass(IncidentEntity.class);
            verify(incidentRepository).save(entityCaptor.capture());
            IncidentEntity saved = entityCaptor.getValue();
            assertEquals("DETECTED", saved.getStatus());
            assertEquals("payment-service", saved.getService());
            assertEquals("critical", saved.getSeverity());
            assertEquals("HighHttpErrorRate", saved.getAlertName());
            assertEquals("fp-001", saved.getAlertFingerprint());
            assertEquals(1, saved.getEvents().size());
            assertEquals("ALERT_RECEIVED", saved.getEvents().get(0).getEventType());

            verify(eventPublisher).publishEvent(any(AlertIngestionService.IncidentDetectedDomainEvent.class));
        }

        @Test
        @DisplayName("Duplicate firing alert deduplicates and appends ALERT_REPEATED event without publishing domain event")
        void duplicateFiringAlertDeduplicates() {
            IncidentEntity existing = new IncidentEntity(
                    "AT-11112222", "fp-001", "payment-service", "critical",
                    "INVESTIGATING", "HighHttpErrorRate", Instant.now());

            when(incidentRepository.findFirstByAlertFingerprintAndStatusIn(eq("fp-001"), anyCollection()))
                    .thenReturn(Optional.of(existing));

            AlertmanagerWebhookPayload payload = createPayload(
                    "firing", "fp-001", "HighHttpErrorRate", "payment-service", "critical");

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);

            assertEquals(1, results.size());
            AlertIngestionResult res = results.get(0);
            assertEquals("DEDUPLICATED", res.action());
            assertEquals("AT-11112222", res.incidentId());

            verify(incidentRepository).save(existing);
            assertEquals(1, existing.getEvents().size());
            assertEquals("ALERT_REPEATED", existing.getEvents().get(0).getEventType());

            verify(eventPublisher, never()).publishEvent(any());
        }

        @Test
        @DisplayName("Firing alert without fingerprint is ignored")
        void firingAlertWithoutFingerprintIgnored() {
            AlertItem alert = new AlertItem(
                    "firing",
                    Map.of("alertname", "NoFingerprint"),
                    Map.of(), Instant.now(), null, null, null
            );
            AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload(
                    "4", "gk", "firing", "rec", Map.of(), Map.of(), Map.of(), "", List.of(alert));

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);

            assertEquals(1, results.size());
            assertEquals("IGNORED", results.get(0).action());
            verify(incidentRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("Resolved Alerts")
    class ResolvedTests {

        @Test
        @DisplayName("Resolved alert transitions active incident to RESOLVED and adds RESOLUTION_RECEIVED event")
        void resolvedAlertResolvesIncident() {
            IncidentEntity existing = new IncidentEntity(
                    "AT-33334444", "fp-002", "order-service", "warning",
                    "DIAGNOSED", "HighLatencyP95", Instant.now().minusSeconds(120));

            when(incidentRepository.findAllByAlertFingerprintAndStatusNot(eq("fp-002"), eq("RESOLVED")))
                    .thenReturn(List.of(existing));

            AlertmanagerWebhookPayload payload = createPayload(
                    "resolved", "fp-002", "HighLatencyP95", "order-service", "warning");

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);

            assertEquals(1, results.size());
            AlertIngestionResult res = results.get(0);
            assertEquals("RESOLVED", res.action());
            assertEquals("AT-33334444", res.incidentId());

            assertEquals("RESOLVED", existing.getStatus());
            assertNotNull(existing.getResolvedAt());
            assertEquals(1, existing.getEvents().size());
            assertEquals("RESOLUTION_RECEIVED", existing.getEvents().get(0).getEventType());

            verify(incidentRepository).save(existing);
        }

        @Test
        @DisplayName("Resolved alert resolves all active duplicate incidents sharing the same fingerprint")
        void resolvedAlertResolvesAllDuplicateIncidents() {
            IncidentEntity first = new IncidentEntity(
                    "AT-33334444", "fp-002", "payment-service", "critical",
                    "DIAGNOSED", "HighHttpErrorRate", Instant.now().minusSeconds(300));
            IncidentEntity second = new IncidentEntity(
                    "AT-55556666", "fp-002", "payment-service", "critical",
                    "DIAGNOSED", "HighHttpErrorRate", Instant.now().minusSeconds(120));

            when(incidentRepository.findAllByAlertFingerprintAndStatusNot(eq("fp-002"), eq("RESOLVED")))
                    .thenReturn(List.of(first, second));

            AlertmanagerWebhookPayload payload = createPayload(
                    "resolved", "fp-002", "HighHttpErrorRate", "payment-service", "critical");

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);

            assertEquals(1, results.size());
            assertEquals("RESOLVED", results.get(0).action());
            assertEquals("AT-33334444", results.get(0).incidentId());

            assertEquals("RESOLVED", first.getStatus());
            assertNotNull(first.getResolvedAt());
            assertEquals("RESOLUTION_RECEIVED", first.getEvents().get(0).getEventType());

            assertEquals("RESOLVED", second.getStatus());
            assertNotNull(second.getResolvedAt());
            assertEquals("RESOLUTION_RECEIVED", second.getEvents().get(0).getEventType());

            verify(incidentRepository).save(first);
            verify(incidentRepository).save(second);
        }

        @Test
        @DisplayName("Resolved alert with no active incident returns IGNORED")
        void resolvedAlertNoActiveIncidentIgnored() {
            when(incidentRepository.findAllByAlertFingerprintAndStatusNot(eq("fp-003"), eq("RESOLVED")))
                    .thenReturn(List.of());

            AlertmanagerWebhookPayload payload = createPayload(
                    "resolved", "fp-003", "NonExistent", "auth-service", "warning");

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);

            assertEquals(1, results.size());
            assertEquals("IGNORED", results.get(0).action());
            verify(incidentRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("Edge Cases")
    class EdgeCaseTests {

        @Test
        @DisplayName("Empty alerts array in payload is ignored")
        void emptyPayloadIgnored() {
            AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload(
                    "4", "gk", "firing", "rec", Map.of(), Map.of(), Map.of(), "", List.of());

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);

            assertEquals(1, results.size());
            assertEquals("IGNORED", results.get(0).action());
            verifyNoInteractions(incidentRepository);
        }

        @Test
        @DisplayName("Unknown alert status is ignored")
        void unknownStatusIgnored() {
            AlertItem alert = new AlertItem(
                    "unknown_status",
                    Map.of("alertname", "Test"),
                    Map.of(), Instant.now(), null, null, "fp-unknown"
            );
            AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload(
                    "4", "gk", "unknown_status", "rec", Map.of(), Map.of(), Map.of(), "", List.of(alert));

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);

            assertEquals(1, results.size());
            assertEquals("IGNORED", results.get(0).action());
        }
    }
}
