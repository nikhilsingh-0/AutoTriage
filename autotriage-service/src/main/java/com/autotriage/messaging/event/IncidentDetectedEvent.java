package com.autotriage.messaging.event;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

/**
 * Transport record published to Kafka topic {@code incident.detected}.
 */
public record IncidentDetectedEvent(
        @JsonProperty("incidentId") String incidentId,
        @JsonProperty("service") String service,
        @JsonProperty("alertName") String alertName,
        @JsonProperty("severity") String severity,
        @JsonProperty("detectedAt") Instant detectedAt,
        @JsonProperty("attempt") int attempt
) {
    public IncidentDetectedEvent(String incidentId, String service, String alertName, String severity, Instant detectedAt) {
        this(incidentId, service, alertName, severity, detectedAt, 1);
    }

    public IncidentDetectedEvent withIncrementedAttempt() {
        return new IncidentDetectedEvent(incidentId, service, alertName, severity, detectedAt, attempt + 1);
    }
}
