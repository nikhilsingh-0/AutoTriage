package com.autotriage.ingestion;

import com.autotriage.ingestion.dto.AlertIngestionResult;
import com.autotriage.ingestion.dto.AlertmanagerWebhookPayload;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * WebMvc slice test for AlertController verifying HTTP status mapping
 * (202 Accepted for firing/dedup, 200 OK for resolved).
 */
@WebMvcTest(AlertController.class)
class AlertControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AlertIngestionService alertIngestionService;

    private static final String FIRING_PAYLOAD = """
            {
              "version": "4",
              "groupKey": "test-group",
              "status": "firing",
              "receiver": "autotriage-webhook",
              "groupLabels": {"alertname": "HighHttpErrorRate"},
              "commonLabels": {"alertname": "HighHttpErrorRate", "service": "payment-service", "severity": "critical"},
              "commonAnnotations": {"summary": "High error rate"},
              "externalURL": "http://alertmanager:9093",
              "alerts": [
                {
                  "status": "firing",
                  "labels": {"alertname": "HighHttpErrorRate", "service": "payment-service", "severity": "critical"},
                  "annotations": {"summary": "High HTTP 5xx error rate on payment-service", "description": "Error rate > 5%"},
                  "startsAt": "2024-01-15T10:00:00Z",
                  "endsAt": "0001-01-01T00:00:00Z",
                  "generatorURL": "http://prometheus:9090/graph",
                  "fingerprint": "fp-http-test-001"
                }
              ]
            }
            """;

    private static final String RESOLVED_PAYLOAD = """
            {
              "version": "4",
              "groupKey": "test-group",
              "status": "resolved",
              "receiver": "autotriage-webhook",
              "groupLabels": {"alertname": "HighHttpErrorRate"},
              "commonLabels": {"alertname": "HighHttpErrorRate", "service": "payment-service", "severity": "critical"},
              "commonAnnotations": {"summary": "Resolved"},
              "externalURL": "http://alertmanager:9093",
              "alerts": [
                {
                  "status": "resolved",
                  "labels": {"alertname": "HighHttpErrorRate", "service": "payment-service", "severity": "critical"},
                  "annotations": {"summary": "Alert resolved"},
                  "startsAt": "2024-01-15T10:00:00Z",
                  "endsAt": "2024-01-15T10:05:00Z",
                  "generatorURL": "http://prometheus:9090/graph",
                  "fingerprint": "fp-http-test-001"
                }
              ]
            }
            """;

    @Test
    @DisplayName("POST /api/v1/alerts with firing payload returns HTTP 202 and CREATED result")
    void firingPayloadReturns202() throws Exception {
        when(alertIngestionService.processWebhook(any(AlertmanagerWebhookPayload.class)))
                .thenReturn(List.of(AlertIngestionResult.created("AT-1024abcd")));

        mockMvc.perform(post("/api/v1/alerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(FIRING_PAYLOAD))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].action", is("CREATED")))
                .andExpect(jsonPath("$[0].incidentId", is("AT-1024abcd")))
                .andExpect(jsonPath("$[0].message", containsString("New incident created")));
    }

    @Test
    @DisplayName("POST /api/v1/alerts with duplicate firing returns HTTP 202 and DEDUPLICATED result")
    void duplicateFiringReturns202Deduplicated() throws Exception {
        when(alertIngestionService.processWebhook(any(AlertmanagerWebhookPayload.class)))
                .thenReturn(List.of(AlertIngestionResult.deduplicated("AT-1024abcd")));

        mockMvc.perform(post("/api/v1/alerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(FIRING_PAYLOAD))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].action", is("DEDUPLICATED")))
                .andExpect(jsonPath("$[0].incidentId", is("AT-1024abcd")));
    }

    @Test
    @DisplayName("POST /api/v1/alerts with resolved payload returns HTTP 200 and RESOLVED result")
    void resolvedPayloadReturns200() throws Exception {
        when(alertIngestionService.processWebhook(any(AlertmanagerWebhookPayload.class)))
                .thenReturn(List.of(AlertIngestionResult.resolved("AT-1024abcd")));

        mockMvc.perform(post("/api/v1/alerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(RESOLVED_PAYLOAD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].action", is("RESOLVED")))
                .andExpect(jsonPath("$[0].incidentId", is("AT-1024abcd")));
    }

    @Test
    @DisplayName("POST /api/v1/alerts with resolved payload and no active incident returns HTTP 200 IGNORED")
    void resolvedNoActiveIncidentReturns200Ignored() throws Exception {
        when(alertIngestionService.processWebhook(any(AlertmanagerWebhookPayload.class)))
                .thenReturn(List.of(AlertIngestionResult.ignored("No active incident found")));

        mockMvc.perform(post("/api/v1/alerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(RESOLVED_PAYLOAD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].action", is("IGNORED")));
    }
}
