package com.autotriage.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.autotriage.domain.DiagnosisEntity;
import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.IncidentEventEntity;
import com.autotriage.domain.InvestigationStepEntity;
import com.autotriage.domain.repository.DiagnosisRepository;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.domain.repository.InvestigationStepRepository;
import com.autotriage.investigation.model.Hypothesis;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(IncidentQueryController.class)
class IncidentQueryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IncidentRepository incidentRepository;

    @MockitoBean
    private DiagnosisRepository diagnosisRepository;

    @MockitoBean
    private InvestigationStepRepository stepRepository;

    @Test
    @DisplayName("GET /api/v1/incidents filters by service, status, or severity")
    void listIncidentsWithFilters() throws Exception {
        Instant now = Instant.parse("2026-10-31T12:00:00Z");
        IncidentEntity incident = new IncidentEntity(
                "AT-1024",
                "fp-hikari-pool",
                "payment-service",
                "CRITICAL",
                "DIAGNOSED",
                "HikariPoolExhausted",
                now
        );

        when(incidentRepository.findWithFilters("payment-service", "DIAGNOSED", "CRITICAL"))
                .thenReturn(List.of(incident));

        mockMvc.perform(get("/api/v1/incidents")
                        .param("service", "payment-service")
                        .param("status", "DIAGNOSED")
                        .param("severity", "CRITICAL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("AT-1024"))
                .andExpect(jsonPath("$[0].service").value("payment-service"))
                .andExpect(jsonPath("$[0].status").value("DIAGNOSED"))
                .andExpect(jsonPath("$[0].severity").value("CRITICAL"))
                .andExpect(jsonPath("$[0].alertName").value("HikariPoolExhausted"));
    }

    @Test
    @DisplayName("GET /api/v1/incidents/{id} returns single incident")
    void getIncidentById() throws Exception {
        Instant now = Instant.parse("2026-10-31T12:00:00Z");
        IncidentEntity incident = new IncidentEntity(
                "AT-1024",
                "fp-hikari-pool",
                "payment-service",
                "CRITICAL",
                "DIAGNOSED",
                "HikariPoolExhausted",
                now
        );

        when(incidentRepository.findById("AT-1024")).thenReturn(Optional.of(incident));

        mockMvc.perform(get("/api/v1/incidents/{id}", "AT-1024"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("AT-1024"))
                .andExpect(jsonPath("$.service").value("payment-service"))
                .andExpect(jsonPath("$.status").value("DIAGNOSED"))
                .andExpect(jsonPath("$.severity").value("CRITICAL"));
    }

    @Test
    @DisplayName("GET /api/v1/incidents/{id}/timeline returns chronological events and tool steps")
    void getTimelineReturnsMergedChronologicalAudit() throws Exception {
        Instant t1 = Instant.parse("2026-10-31T12:00:00Z");
        Instant t2 = Instant.parse("2026-10-31T12:00:05Z");
        Instant t3 = Instant.parse("2026-10-31T12:00:10Z");

        IncidentEntity incident = new IncidentEntity(
                "AT-1024",
                "fp-hikari-pool",
                "payment-service",
                "CRITICAL",
                "DIAGNOSED",
                "HikariPoolExhausted",
                t1
        );

        IncidentEventEntity event1 = new IncidentEventEntity(incident, "ALERT_RECEIVED", "Alert webhook received", t1);
        IncidentEventEntity event2 = new IncidentEventEntity(incident, "INVESTIGATION_COMPLETED", "Diagnosis complete", t3);
        incident.setEvents(List.of(event1, event2));

        InvestigationStepEntity step1 = new InvestigationStepEntity(
                incident,
                1,
                "getDatabaseMetrics",
                "{\"service\":\"payment-service\"}",
                "{\"active\":10,\"idle\":0,\"max\":10}"
        );
        step1.setExecutedAt(t2);

        when(incidentRepository.findById("AT-1024")).thenReturn(Optional.of(incident));
        when(stepRepository.findByIncidentIdOrderByStepNumberAsc("AT-1024")).thenReturn(List.of(step1));

        mockMvc.perform(get("/api/v1/incidents/{id}/timeline", "AT-1024"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incidentId").value("AT-1024"))
                .andExpect(jsonPath("$.service").value("payment-service"))
                .andExpect(jsonPath("$.totalSteps").value(1))
                .andExpect(jsonPath("$.totalEvents").value(2))
                .andExpect(jsonPath("$.timeline[0].entryType").value("EVENT"))
                .andExpect(jsonPath("$.timeline[0].title").value("ALERT_RECEIVED"))
                .andExpect(jsonPath("$.timeline[1].entryType").value("TOOL_STEP"))
                .andExpect(jsonPath("$.timeline[1].stepNumber").value(1))
                .andExpect(jsonPath("$.timeline[1].toolInput").value("{\"service\":\"payment-service\"}"))
                .andExpect(jsonPath("$.timeline[2].entryType").value("EVENT"))
                .andExpect(jsonPath("$.timeline[2].title").value("INVESTIGATION_COMPLETED"));
    }

    @Test
    @DisplayName("GET /api/v1/incidents/{id}/timeline returns 404 when incident not found")
    void getTimelineUnknownReturns404() throws Exception {
        when(incidentRepository.findById("AT-unknown")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/incidents/{id}/timeline", "AT-unknown"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INCIDENT_NOT_FOUND"));
    }

    @Test
    @DisplayName("GET /api/v1/incidents/{id}/diagnosis returns structured V2 diagnosis")
    void getDiagnosisReturnsV2Diagnosis() throws Exception {
        Instant now = Instant.parse("2026-10-31T12:00:15Z");
        IncidentEntity incident = new IncidentEntity(
                "AT-1024",
                "fp-hikari-pool",
                "payment-service",
                "CRITICAL",
                "DIAGNOSED",
                "HikariPoolExhausted",
                now
        );

        DiagnosisEntity diagnosis = new DiagnosisEntity(
                incident,
                "HikariCP Database Connection Pool Exhaustion",
                "HIGH",
                "Corroborated by telemetry",
                "Pool exhausted"
        );
        diagnosis.setCreatedAt(now);
        diagnosis.setHypothesesList(List.of(new Hypothesis("DB Pool Exhaustion", "SUPPORTED", "active=10/10")));
        diagnosis.setSupportingEvidenceList(List.of("18 threads blocked"));
        diagnosis.setRecommendedActionsList(List.of("Increase pool size"));

        when(diagnosisRepository.findByIncident_Id("AT-1024")).thenReturn(Optional.of(diagnosis));

        mockMvc.perform(get("/api/v1/incidents/{id}/diagnosis", "AT-1024"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incidentId").value("AT-1024"))
                .andExpect(jsonPath("$.probableRootCause").value("HikariCP Database Connection Pool Exhaustion"))
                .andExpect(jsonPath("$.confidence").value("HIGH"))
                .andExpect(jsonPath("$.hypotheses[0].hypothesis").value("DB Pool Exhaustion"))
                .andExpect(jsonPath("$.hypotheses[0].status").value("SUPPORTED"))
                .andExpect(jsonPath("$.supportingEvidence[0]").value("18 threads blocked"))
                .andExpect(jsonPath("$.recommendedActions[0]").value("Increase pool size"));
    }

    @Test
    @DisplayName("GET /api/v1/incidents/{id}/diagnosis returns 404 when not found")
    void getDiagnosisNotFoundReturns404() throws Exception {
        when(diagnosisRepository.findByIncident_Id("AT-none")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/incidents/{id}/diagnosis", "AT-none"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INCIDENT_NOT_FOUND"));
    }
}
