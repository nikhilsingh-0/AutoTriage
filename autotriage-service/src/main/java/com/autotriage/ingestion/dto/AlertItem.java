package com.autotriage.ingestion.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AlertItem(
        @JsonProperty("status") String status,
        @JsonProperty("labels") Map<String, String> labels,
        @JsonProperty("annotations") Map<String, String> annotations,
        @JsonProperty("startsAt") Instant startsAt,
        @JsonProperty("endsAt") Instant endsAt,
        @JsonProperty("generatorURL") String generatorURL,
        @JsonProperty("fingerprint") String fingerprint
) {
    public String alertName() {
        return labels != null ? labels.getOrDefault("alertname", "unknown") : "unknown";
    }

    public String service() {
        return labels != null ? labels.getOrDefault("service", labels.getOrDefault("job", "unknown")) : "unknown";
    }

    public String severity() {
        return labels != null ? labels.getOrDefault("severity", "warning") : "warning";
    }

    public String summary() {
        return annotations != null ? annotations.getOrDefault("summary", "") : "";
    }

    public String description() {
        return annotations != null ? annotations.getOrDefault("description", "") : "";
    }
}
