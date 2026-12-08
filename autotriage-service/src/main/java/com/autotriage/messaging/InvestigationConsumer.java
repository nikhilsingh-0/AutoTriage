package com.autotriage.messaging;

import com.autotriage.domain.DiagnosisEntity;
import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.repository.DiagnosisRepository;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.investigation.AgentOrchestrator;
import com.autotriage.investigation.model.StructuredDiagnosis;
import com.autotriage.messaging.event.IncidentDetectedEvent;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumes {@link IncidentDetectedEvent} from Kafka topic {@code incident.detected}.
 * <p>
 * Enforces strict <b>Consumer Idempotency</b> per Architecture Section 6:
 * If an incident's status is no longer {@code DETECTED} (e.g. already {@code INVESTIGATING},
 * {@code DIAGNOSED}, or {@code RESOLVED}), the message is acknowledged and discarded
 * immediately to prevent duplicate investigations and wasted LLM tokens.
 * <p>
 * Coordinates Phase 7 AI investigation orchestration, step interception, and diagnosis persistence.
 */
@Component
public class InvestigationConsumer {

    private static final Logger log = LoggerFactory.getLogger(InvestigationConsumer.class);

    private final IncidentRepository incidentRepository;
    private final DiagnosisRepository diagnosisRepository;
    private final AgentOrchestrator agentOrchestrator;

    @Autowired
    public InvestigationConsumer(
            IncidentRepository incidentRepository,
            DiagnosisRepository diagnosisRepository,
            AgentOrchestrator agentOrchestrator) {
        this.incidentRepository = incidentRepository;
        this.diagnosisRepository = diagnosisRepository;
        this.agentOrchestrator = agentOrchestrator;
    }

    @KafkaListener(
            topics = "${autotriage.kafka.topic:incident.detected}",
            groupId = "${spring.kafka.consumer.group-id:autotriage-investigation-group}",
            autoStartup = "${autotriage.kafka.listener.auto-startup:true}"
    )
    @Transactional
    public void consume(IncidentDetectedEvent event) {
        log.info("event=investigation_event_received incidentId={} service={} attempt={}",
                event.incidentId(), event.service(), event.attempt());

        Optional<IncidentEntity> optIncident = incidentRepository.findById(event.incidentId());
        if (optIncident.isEmpty()) {
            log.warn("event=investigation_incident_not_found incidentId={}", event.incidentId());
            return;
        }

        IncidentEntity incident = optIncident.get();

        // Consumer Idempotency Guard (Section 6)
        // If status != DETECTED, the message is acknowledged and discarded immediately
        if (!"DETECTED".equalsIgnoreCase(incident.getStatus())) {
            log.info("event=duplicate_investigation_discarded incidentId={} currentStatus={}",
                    incident.getId(), incident.getStatus());
            return;
        }

        // 1. Transition status: DETECTED -> INVESTIGATING
        incident.setStatus("INVESTIGATING");
        incident.addEvent("INVESTIGATION_STARTED",
                "Investigation initiated for service " + incident.getService() + " via event streaming");
        incident = incidentRepository.save(incident);

        log.info("event=investigation_started incidentId={} service={}",
                incident.getId(), incident.getService());

        // 2. Run Phase 7 Investigation via AgentOrchestrator
        try {
            StructuredDiagnosis diagnosisResult = agentOrchestrator.investigate(
                    incident.getId(),
                    incident.getService(),
                    incident.getTitle(),
                    incident.getSeverity()
            );

            // 3. Persist Structured Diagnosis in PostgreSQL diagnosis table
            DiagnosisEntity diagnosisEntity = new DiagnosisEntity(
                    incident,
                    diagnosisResult.probableRootCause(),
                    diagnosisResult.confidence(),
                    diagnosisResult.confidenceReasoning(),
                    diagnosisResult.summary()
            );
            diagnosisEntity.setHypothesesList(diagnosisResult.hypotheses());
            diagnosisEntity.setSupportingEvidenceList(diagnosisResult.supportingEvidence());
            diagnosisEntity.setContradictingEvidenceList(diagnosisResult.contradictingEvidence());
            diagnosisEntity.setRecommendedActionsList(diagnosisResult.recommendedActions());

            diagnosisRepository.save(diagnosisEntity);

            // 4. Transition status: INVESTIGATING -> DIAGNOSED & emit timeline event
            incident.setStatus("DIAGNOSED");
            incident.addEvent("INVESTIGATION_COMPLETED",
                    "Investigation completed. Root cause: " + diagnosisResult.probableRootCause()
                            + " [Confidence: " + diagnosisResult.confidence() + "]");
            incidentRepository.save(incident);

            log.info("event=investigation_completed incidentId={} rootCause='{}' confidence={}",
                    incident.getId(), diagnosisResult.probableRootCause(), diagnosisResult.confidence());

        } catch (Exception e) {
            log.error("event=investigation_error incidentId={} error={}", incident.getId(), e.getMessage(), e);
        }
    }
}
