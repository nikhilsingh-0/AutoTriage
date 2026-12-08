package com.autotriage.messaging;

import com.autotriage.domain.DiagnosisEntity;
import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.repository.DiagnosisRepository;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.investigation.AgentOrchestrator;
import com.autotriage.investigation.model.Hypothesis;
import com.autotriage.investigation.model.StructuredDiagnosis;
import com.autotriage.messaging.event.IncidentDetectedEvent;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InvestigationConsumerTest {

    @Mock
    private IncidentRepository incidentRepository;

    @Mock
    private DiagnosisRepository diagnosisRepository;

    @Mock
    private AgentOrchestrator agentOrchestrator;

    private InvestigationConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new InvestigationConsumer(incidentRepository, diagnosisRepository, agentOrchestrator);
    }

    private IncidentDetectedEvent testEvent(String incidentId) {
        return new IncidentDetectedEvent(
                incidentId, "payment-service", "DbPoolExhaustion", "critical", Instant.now(), 1);
    }

    @Test
    @DisplayName("Transitions DETECTED incident through INVESTIGATING to DIAGNOSED and saves Diagnosis")
    void consumesDetectedIncidentAndCompletesInvestigation() {
        IncidentEntity incident = new IncidentEntity(
                "AT-12345678", "fp-pool", "payment-service", "critical",
                "DETECTED", "DbPoolExhaustion", Instant.now());

        when(incidentRepository.findById("AT-12345678")).thenReturn(Optional.of(incident));
        when(incidentRepository.save(any(IncidentEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        StructuredDiagnosis mockDiagnosis = new StructuredDiagnosis(
                "AT-12345678",
                "payment-service",
                "HikariCP Database Connection Pool Exhaustion",
                "HIGH",
                "Corroborated by 2 independent signals.",
                "Payment service connection starvation.",
                List.of(new Hypothesis("HikariCP exhaustion", "SUPPORTED", "Active=10/10")),
                List.of("HikariCP pool saturated (10/10)"),
                List.of("CPU usage normal at 34%"),
                List.of("Increase pool size")
        );
        when(agentOrchestrator.investigate("AT-12345678", "payment-service", "DbPoolExhaustion", "critical"))
                .thenReturn(mockDiagnosis);

        consumer.consume(testEvent("AT-12345678"));

        // Verify diagnosis persistence
        ArgumentCaptor<DiagnosisEntity> diagCaptor = ArgumentCaptor.forClass(DiagnosisEntity.class);
        verify(diagnosisRepository).save(diagCaptor.capture());
        DiagnosisEntity savedDiag = diagCaptor.getValue();
        assertEquals("HikariCP Database Connection Pool Exhaustion", savedDiag.getRootCause());
        assertEquals("HIGH", savedDiag.getConfidence());

        // Verify incident transitioned to DIAGNOSED with timeline events
        ArgumentCaptor<IncidentEntity> captor = ArgumentCaptor.forClass(IncidentEntity.class);
        verify(incidentRepository, atLeast(2)).save(captor.capture());

        IncidentEntity finalSaved = captor.getAllValues().get(captor.getAllValues().size() - 1);
        assertEquals("DIAGNOSED", finalSaved.getStatus());
        assertEquals(2, finalSaved.getEvents().size());
        assertEquals("INVESTIGATION_STARTED", finalSaved.getEvents().get(0).getEventType());
        assertEquals("INVESTIGATION_COMPLETED", finalSaved.getEvents().get(1).getEventType());
    }

    @Test
    @DisplayName("Idempotency Guard: Discards duplicate event when incident is already INVESTIGATING")
    void idempotencyGuardDiscardsWhenAlreadyInvestigating() {
        IncidentEntity incident = new IncidentEntity(
                "AT-12345678", "fp-pool", "payment-service", "critical",
                "INVESTIGATING", "DbPoolExhaustion", Instant.now());

        when(incidentRepository.findById("AT-12345678")).thenReturn(Optional.of(incident));

        consumer.consume(testEvent("AT-12345678"));

        verify(incidentRepository, never()).save(any());
        verifyNoInteractions(agentOrchestrator);
        verifyNoInteractions(diagnosisRepository);
        assertEquals("INVESTIGATING", incident.getStatus());
    }

    @Test
    @DisplayName("Idempotency Guard: Discards duplicate event when incident is DIAGNOSED")
    void idempotencyGuardDiscardsWhenDiagnosed() {
        IncidentEntity incident = new IncidentEntity(
                "AT-12345678", "fp-pool", "payment-service", "critical",
                "DIAGNOSED", "DbPoolExhaustion", Instant.now());

        when(incidentRepository.findById("AT-12345678")).thenReturn(Optional.of(incident));

        consumer.consume(testEvent("AT-12345678"));

        verify(incidentRepository, never()).save(any());
        verifyNoInteractions(agentOrchestrator);
        verifyNoInteractions(diagnosisRepository);
        assertEquals("DIAGNOSED", incident.getStatus());
    }

    @Test
    @DisplayName("Idempotency Guard: Discards duplicate event when incident is RESOLVED")
    void idempotencyGuardDiscardsWhenResolved() {
        IncidentEntity incident = new IncidentEntity(
                "AT-12345678", "fp-pool", "payment-service", "critical",
                "RESOLVED", "DbPoolExhaustion", Instant.now());

        when(incidentRepository.findById("AT-12345678")).thenReturn(Optional.of(incident));

        consumer.consume(testEvent("AT-12345678"));

        verify(incidentRepository, never()).save(any());
        verifyNoInteractions(agentOrchestrator);
        verifyNoInteractions(diagnosisRepository);
        assertEquals("RESOLVED", incident.getStatus());
    }

    @Test
    @DisplayName("Discards event safely when incident is not found in database")
    void discardsEventWhenIncidentNotFound() {
        when(incidentRepository.findById("AT-nonexistent")).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> consumer.consume(testEvent("AT-nonexistent")));

        verify(incidentRepository, never()).save(any());
        verifyNoInteractions(agentOrchestrator);
        verifyNoInteractions(diagnosisRepository);
    }
}
