package com.autotriage.api;

import com.autotriage.api.dto.DiagnosisDetailResponse;
import com.autotriage.api.dto.IncidentQueryItem;
import com.autotriage.api.dto.TimelineEntry;
import com.autotriage.api.dto.TimelineResponse;
import com.autotriage.domain.DiagnosisEntity;
import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.IncidentEventEntity;
import com.autotriage.domain.InvestigationStepEntity;
import com.autotriage.domain.repository.DiagnosisRepository;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.domain.repository.InvestigationStepRepository;
import com.autotriage.exception.IncidentNotFoundException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API Controller for Incident Querying, Timeline Audit, and Diagnosis Retrieval.
 * Implements Architecture Section 11:
 * <ul>
 *   <li>{@code GET /api/v1/incidents}: Filter by service, status, or severity</li>
 *   <li>{@code GET /api/v1/incidents/{id}}: Retrieve single incident details</li>
 *   <li>{@code GET /api/v1/incidents/{id}/timeline}: Chronological audit of alerts, steps, and lifecycle transitions</li>
 *   <li>{@code GET /api/v1/incidents/{id}/diagnosis}: Structured RCA and computed confidence</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/incidents")
@Transactional(readOnly = true)
public class IncidentQueryController {

    private static final Logger log = LoggerFactory.getLogger(IncidentQueryController.class);

    private final IncidentRepository incidentRepository;
    private final DiagnosisRepository diagnosisRepository;
    private final InvestigationStepRepository stepRepository;

    public IncidentQueryController(
            IncidentRepository incidentRepository,
            DiagnosisRepository diagnosisRepository,
            InvestigationStepRepository stepRepository) {
        this.incidentRepository = incidentRepository;
        this.diagnosisRepository = diagnosisRepository;
        this.stepRepository = stepRepository;
    }

    /**
     * Filter incidents by service, status, or severity.
     */
    @GetMapping
    public List<IncidentQueryItem> listIncidents(
            @RequestParam(required = false) String service,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String severity) {

        log.debug("event=query_incidents service={} status={} severity={}", service, status, severity);

        List<IncidentEntity> entities = incidentRepository.findWithFilters(service, status, severity);

        return entities.stream().map(i -> new IncidentQueryItem(
                i.getId(),
                i.getService(),
                i.getSeverity(),
                i.getStatus(),
                i.getAlertName(),
                i.getAlertFingerprint(),
                i.getDetectedAt(),
                i.getResolvedAt(),
                i.getEvents() != null ? i.getEvents().size() : 0
        )).toList();
    }

    /**
     * Retrieve single incident by its unique ID.
     */
    @GetMapping("/{id}")
    public ResponseEntity<IncidentQueryItem> getIncident(@PathVariable String id) {
        log.debug("event=get_incident incidentId={}", id);

        IncidentEntity i = incidentRepository.findById(id)
                .orElseThrow(() -> new IncidentNotFoundException("Incident not found: " + id));

        return ResponseEntity.ok(new IncidentQueryItem(
                i.getId(),
                i.getService(),
                i.getSeverity(),
                i.getStatus(),
                i.getAlertName(),
                i.getAlertFingerprint(),
                i.getDetectedAt(),
                i.getResolvedAt(),
                i.getEvents() != null ? i.getEvents().size() : 0
        ));
    }

    /**
     * Chronological audit of alerts, investigation steps, and lifecycle transitions.
     */
    @GetMapping("/{id}/timeline")
    public ResponseEntity<TimelineResponse> getIncidentTimeline(@PathVariable String id) {
        log.debug("event=get_timeline incidentId={}", id);

        IncidentEntity incident = incidentRepository.findById(id)
                .orElseThrow(() -> new IncidentNotFoundException("Incident not found: " + id));

        List<TimelineEntry> timeline = new ArrayList<>();

        // 1. Gather lifecycle events (ALERT_RECEIVED, INVESTIGATION_STARTED, INVESTIGATION_COMPLETED, RESOLVED, etc.)
        if (incident.getEvents() != null) {
            for (IncidentEventEntity ev : incident.getEvents()) {
                timeline.add(new TimelineEntry(
                        "EVENT",
                        ev.getOccurredAt(),
                        ev.getEventType(),
                        ev.getDescription(),
                        null,
                        null,
                        null
                ));
            }
        }

        // 2. Gather automated investigation tool steps
        List<InvestigationStepEntity> steps = stepRepository.findByIncidentIdOrderByStepNumberAsc(id);
        for (InvestigationStepEntity step : steps) {
            timeline.add(new TimelineEntry(
                    "TOOL_STEP",
                    step.getExecutedAt(),
                    "Step " + step.getStepNumber() + ": " + step.getToolName(),
                    "Tool execution: " + step.getToolName(),
                    step.getStepNumber(),
                    step.getToolInput(),
                    step.getToolOutput()
            ));
        }

        // 3. Sort chronologically ascending
        timeline.sort(Comparator.comparing(TimelineEntry::timestamp, Comparator.nullsLast(Instant::compareTo)));

        TimelineResponse response = new TimelineResponse(
                incident.getId(),
                incident.getService(),
                incident.getSeverity(),
                incident.getStatus(),
                incident.getAlertName(),
                incident.getDetectedAt(),
                incident.getResolvedAt(),
                steps.size(),
                incident.getEvents() != null ? incident.getEvents().size() : 0,
                timeline
        );

        return ResponseEntity.ok(response);
    }

    /**
     * Structured RCA and computed confidence for an incident.
     */
    @GetMapping("/{id}/diagnosis")
    public ResponseEntity<DiagnosisDetailResponse> getDiagnosis(@PathVariable String id) {
        log.debug("event=get_diagnosis incidentId={}", id);

        Optional<DiagnosisEntity> optDiag = diagnosisRepository.findByIncident_Id(id);
        if (optDiag.isPresent()) {
            DiagnosisEntity d = optDiag.get();
            DiagnosisDetailResponse resp = new DiagnosisDetailResponse(
                    d.getIncident().getId(),
                    d.getRootCause(),
                    d.getConfidence(),
                    d.getConfidenceReasoning(),
                    d.getSummary(),
                    d.getHypothesesList(),
                    d.getSupportingEvidenceList(),
                    d.getContradictingEvidenceList(),
                    d.getRecommendedActionsList(),
                    d.getCreatedAt()
            );
            return ResponseEntity.ok(resp);
        }

        throw new IncidentNotFoundException("Diagnosis not found for incident " + id);
    }
}
