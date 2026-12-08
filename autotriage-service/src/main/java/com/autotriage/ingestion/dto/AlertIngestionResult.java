package com.autotriage.ingestion.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record AlertIngestionResult(
        @JsonProperty("incidentId") String incidentId,
        @JsonProperty("action") String action,
        @JsonProperty("message") String message
) {
    public static AlertIngestionResult created(String incidentId) {
        return new AlertIngestionResult(incidentId, "CREATED",
                "New incident created from alert");
    }

    public static AlertIngestionResult deduplicated(String incidentId) {
        return new AlertIngestionResult(incidentId, "DEDUPLICATED",
                "Alert deduplicated against existing active incident");
    }

    public static AlertIngestionResult resolved(String incidentId) {
        return new AlertIngestionResult(incidentId, "RESOLVED",
                "Incident resolved from Alertmanager resolution");
    }

    public static AlertIngestionResult ignored(String reason) {
        return new AlertIngestionResult(null, "IGNORED", reason);
    }
}
