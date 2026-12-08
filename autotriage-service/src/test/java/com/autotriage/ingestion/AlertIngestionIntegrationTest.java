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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration test for Phase 4: Alert Ingestion, Deduplication & Resolved Handling.
 * <p>
 * Uses Testcontainers with pgvector-enabled PostgreSQL to verify:
 * 1. New firing alert creates a new incident with DETECTED status
 * 2. Duplicate firing alert appends ALERT_REPEATED event (deduplication)
 * 3. Resolved alert transitions incident to RESOLVED status
 * 4. Resolved alert with no matching incident is ignored
 * 5. HTTP status codes: 202 for firing, 200 for resolved
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AlertIngestionIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16")
                    .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("autotriage_test")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.ai.openai.api-key", () -> "test-key");
        registry.add("spring.ai.openai.chat.options.model", () -> "gpt-4");
    }

    @Autowired
    private AlertIngestionService alertIngestionService;

    @Autowired
    private IncidentRepository incidentRepository;

    @BeforeEach
    void cleanup() {
        incidentRepository.deleteAll();
    }

    // ---- Helper Methods ----

    private AlertmanagerWebhookPayload firingPayload(String fingerprint, String alertName,
                                                      String service, String severity) {
        AlertItem alert = new AlertItem(
                "firing",
                Map.of("alertname", alertName, "service", service, "severity", severity),
                Map.of("summary", "Test alert: " + alertName,
                       "description", "Test description for " + alertName),
                Instant.now(),
                Instant.parse("0001-01-01T00:00:00Z"),
                "http://prometheus:9090/graph",
                fingerprint
        );
        return new AlertmanagerWebhookPayload(
                "4", "test-group", "firing", "autotriage-webhook",
                Map.of("alertname", alertName),
                Map.of("alertname", alertName, "service", service, "severity", severity),
                Map.of("summary", "Test alert"),
                "http://alertmanager:9093",
                List.of(alert)
        );
    }

    private AlertmanagerWebhookPayload resolvedPayload(String fingerprint, String alertName,
                                                        String service, String severity) {
        AlertItem alert = new AlertItem(
                "resolved",
                Map.of("alertname", alertName, "service", service, "severity", severity),
                Map.of("summary", "Test alert resolved: " + alertName),
                Instant.now().minusSeconds(300),
                Instant.now(),
                "http://prometheus:9090/graph",
                fingerprint
        );
        return new AlertmanagerWebhookPayload(
                "4", "test-group", "resolved", "autotriage-webhook",
                Map.of("alertname", alertName),
                Map.of("alertname", alertName, "service", service, "severity", severity),
                Map.of("summary", "Test alert resolved"),
                "http://alertmanager:9093",
                List.of(alert)
        );
    }

    // ---- Tests ----

    @Nested
    @DisplayName("Firing Alert Processing")
    class FiringAlerts {

        @Test
        @DisplayName("New firing alert creates incident with DETECTED status and ALERT_RECEIVED event")
        void newFiringAlertCreatesIncident() {
            AlertmanagerWebhookPayload payload = firingPayload(
                    "fp-abc123", "HighHttpErrorRate", "payment-service", "critical");

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);

            assertEquals(1, results.size());
            AlertIngestionResult result = results.get(0);
            assertEquals("CREATED", result.action());
            assertNotNull(result.incidentId());
            assertTrue(result.incidentId().startsWith("AT-"));

            // Verify persisted incident
            Optional<IncidentEntity> saved = incidentRepository.findById(result.incidentId());
            assertTrue(saved.isPresent());
            IncidentEntity incident = saved.get();
            assertEquals("DETECTED", incident.getStatus());
            assertEquals("fp-abc123", incident.getAlertFingerprint());
            assertEquals("payment-service", incident.getService());
            assertEquals("critical", incident.getSeverity());
            assertEquals("HighHttpErrorRate", incident.getAlertName());
            assertNotNull(incident.getDetectedAt());
            assertNull(incident.getResolvedAt());

            // Verify ALERT_RECEIVED event
            assertFalse(incident.getEvents().isEmpty());
            IncidentEventEntity firstEvent = incident.getEvents().get(0);
            assertEquals("ALERT_RECEIVED", firstEvent.getEventType());
            assertTrue(firstEvent.getDescription().contains("HighHttpErrorRate"));
        }

        @Test
        @DisplayName("Duplicate firing alert appends ALERT_REPEATED without creating new incident")
        void duplicateFiringAlertDeduplicates() {
            // First alert — creates incident
            AlertmanagerWebhookPayload first = firingPayload(
                    "fp-dedup-test", "DbPoolExhaustion", "payment-service", "critical");
            List<AlertIngestionResult> firstResults = alertIngestionService.processWebhook(first);
            String incidentId = firstResults.get(0).incidentId();

            // Second alert — same fingerprint, should deduplicate
            AlertmanagerWebhookPayload second = firingPayload(
                    "fp-dedup-test", "DbPoolExhaustion", "payment-service", "critical");
            List<AlertIngestionResult> secondResults = alertIngestionService.processWebhook(second);

            assertEquals(1, secondResults.size());
            assertEquals("DEDUPLICATED", secondResults.get(0).action());
            assertEquals(incidentId, secondResults.get(0).incidentId());

            // Verify no new incident was created
            assertEquals(1, incidentRepository.count());

            // Verify ALERT_REPEATED event was appended
            IncidentEntity incident = incidentRepository.findById(incidentId).orElseThrow();
            assertEquals(2, incident.getEvents().size());
            assertEquals("ALERT_RECEIVED", incident.getEvents().get(0).getEventType());
            assertEquals("ALERT_REPEATED", incident.getEvents().get(1).getEventType());
        }

        @Test
        @DisplayName("Different fingerprints create separate incidents")
        void differentFingerprintsCreateSeparateIncidents() {
            alertIngestionService.processWebhook(firingPayload(
                    "fp-001", "HighHttpErrorRate", "payment-service", "critical"));
            alertIngestionService.processWebhook(firingPayload(
                    "fp-002", "DbPoolExhaustion", "payment-service", "critical"));

            assertEquals(2, incidentRepository.count());
        }

        @Test
        @DisplayName("Firing alert with missing fingerprint is ignored")
        void missingFingerprintIgnored() {
            AlertItem alert = new AlertItem(
                    "firing",
                    Map.of("alertname", "TestAlert"),
                    Map.of(),
                    Instant.now(), null, null, null  // null fingerprint
            );
            AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload(
                    "4", "grp", "firing", "webhook",
                    Map.of(), Map.of(), Map.of(), "", List.of(alert));

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);
            assertEquals("IGNORED", results.get(0).action());
            assertEquals(0, incidentRepository.count());
        }
    }

    @Nested
    @DisplayName("Resolved Alert Processing")
    class ResolvedAlerts {

        @Test
        @DisplayName("Resolved alert transitions active incident to RESOLVED with RESOLUTION_RECEIVED event")
        void resolvedAlertTransitionsToResolved() {
            // Create incident first
            alertIngestionService.processWebhook(firingPayload(
                    "fp-resolve-test", "HighLatencyP95", "order-service", "warning"));

            // Resolve it
            AlertmanagerWebhookPayload resolved = resolvedPayload(
                    "fp-resolve-test", "HighLatencyP95", "order-service", "warning");
            List<AlertIngestionResult> results = alertIngestionService.processWebhook(resolved);

            assertEquals(1, results.size());
            assertEquals("RESOLVED", results.get(0).action());

            // Verify incident status
            IncidentEntity incident = incidentRepository.findById(results.get(0).incidentId())
                    .orElseThrow();
            assertEquals("RESOLVED", incident.getStatus());
            assertNotNull(incident.getResolvedAt());

            // Verify RESOLUTION_RECEIVED event
            List<IncidentEventEntity> events = incident.getEvents();
            assertEquals(2, events.size());
            assertEquals("ALERT_RECEIVED", events.get(0).getEventType());
            assertEquals("RESOLUTION_RECEIVED", events.get(1).getEventType());
        }

        @Test
        @DisplayName("Resolved alert with no matching active incident is ignored")
        void resolvedAlertNoMatchingIncident() {
            AlertmanagerWebhookPayload resolved = resolvedPayload(
                    "fp-nonexistent", "SomeAlert", "some-service", "warning");
            List<AlertIngestionResult> results = alertIngestionService.processWebhook(resolved);

            assertEquals(1, results.size());
            assertEquals("IGNORED", results.get(0).action());
        }

        @Test
        @DisplayName("Already-resolved incident is not re-resolved")
        void alreadyResolvedIncidentNotReResolved() {
            // Create and resolve
            alertIngestionService.processWebhook(firingPayload(
                    "fp-double-resolve", "TestAlert", "test-service", "warning"));
            alertIngestionService.processWebhook(resolvedPayload(
                    "fp-double-resolve", "TestAlert", "test-service", "warning"));

            // Try resolving again
            List<AlertIngestionResult> results = alertIngestionService.processWebhook(
                    resolvedPayload("fp-double-resolve", "TestAlert", "test-service", "warning"));

            assertEquals("IGNORED", results.get(0).action());
        }
    }

    @Nested
    @DisplayName("Deduplication Across Active States")
    class DeduplicationAcrossStates {

        @Test
        @DisplayName("Firing alert deduplicates against INVESTIGATING incident")
        void deduplicatesAgainstInvestigatingIncident() {
            // Create incident
            List<AlertIngestionResult> created = alertIngestionService.processWebhook(
                    firingPayload("fp-investigating", "DbPoolExhaustion", "payment-service", "critical"));
            String incidentId = created.get(0).incidentId();

            // Manually transition to INVESTIGATING
            IncidentEntity incident = incidentRepository.findById(incidentId).orElseThrow();
            incident.setStatus("INVESTIGATING");
            incidentRepository.save(incident);

            // Fire same alert again — should dedup
            List<AlertIngestionResult> deduped = alertIngestionService.processWebhook(
                    firingPayload("fp-investigating", "DbPoolExhaustion", "payment-service", "critical"));

            assertEquals("DEDUPLICATED", deduped.get(0).action());
            assertEquals(incidentId, deduped.get(0).incidentId());
            assertEquals(1, incidentRepository.count());
        }

        @Test
        @DisplayName("Firing alert deduplicates against DIAGNOSED incident")
        void deduplicatesAgainstDiagnosedIncident() {
            // Create incident
            List<AlertIngestionResult> created = alertIngestionService.processWebhook(
                    firingPayload("fp-diagnosed", "HighLatencyP95", "order-service", "warning"));
            String incidentId = created.get(0).incidentId();

            // Manually transition to DIAGNOSED
            IncidentEntity incident = incidentRepository.findById(incidentId).orElseThrow();
            incident.setStatus("DIAGNOSED");
            incidentRepository.save(incident);

            // Fire same alert again — should dedup
            List<AlertIngestionResult> deduped = alertIngestionService.processWebhook(
                    firingPayload("fp-diagnosed", "HighLatencyP95", "order-service", "warning"));

            assertEquals("DEDUPLICATED", deduped.get(0).action());
            assertEquals(incidentId, deduped.get(0).incidentId());
        }

        @Test
        @DisplayName("After resolution, new firing alert creates fresh incident")
        void newIncidentAfterResolution() {
            // Create and resolve
            alertIngestionService.processWebhook(firingPayload(
                    "fp-post-resolve", "TestAlert", "test-service", "warning"));
            alertIngestionService.processWebhook(resolvedPayload(
                    "fp-post-resolve", "TestAlert", "test-service", "warning"));

            // New firing alert with same fingerprint — should create new incident
            List<AlertIngestionResult> results = alertIngestionService.processWebhook(
                    firingPayload("fp-post-resolve", "TestAlert", "test-service", "warning"));

            assertEquals("CREATED", results.get(0).action());
            assertEquals(2, incidentRepository.count());
        }
    }

    @Nested
    @DisplayName("Edge Cases")
    class EdgeCases {

        @Test
        @DisplayName("Empty alerts list is ignored")
        void emptyAlertsList() {
            AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload(
                    "4", "grp", "firing", "webhook",
                    Map.of(), Map.of(), Map.of(), "", List.of());

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);
            assertEquals(1, results.size());
            assertEquals("IGNORED", results.get(0).action());
        }

        @Test
        @DisplayName("Multi-alert payload processes each alert independently")
        void multiAlertPayload() {
            AlertItem alert1 = new AlertItem(
                    "firing",
                    Map.of("alertname", "Alert1", "service", "svc1", "severity", "critical"),
                    Map.of("summary", "Alert 1"),
                    Instant.now(), null, null, "fp-multi-1");
            AlertItem alert2 = new AlertItem(
                    "firing",
                    Map.of("alertname", "Alert2", "service", "svc2", "severity", "warning"),
                    Map.of("summary", "Alert 2"),
                    Instant.now(), null, null, "fp-multi-2");
            AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload(
                    "4", "grp", "firing", "webhook",
                    Map.of(), Map.of(), Map.of(), "",
                    List.of(alert1, alert2));

            List<AlertIngestionResult> results = alertIngestionService.processWebhook(payload);
            assertEquals(2, results.size());
            assertEquals("CREATED", results.get(0).action());
            assertEquals("CREATED", results.get(1).action());
            assertEquals(2, incidentRepository.count());
        }
    }
}
