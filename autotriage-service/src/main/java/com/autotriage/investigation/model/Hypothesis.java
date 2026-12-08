package com.autotriage.investigation.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record Hypothesis(
        @JsonProperty("hypothesis") String hypothesis,
        @JsonProperty("status") String status,
        @JsonProperty("evidence") String evidence
) {
    public static final String STATUS_SUPPORTED = "SUPPORTED";
    public static final String STATUS_REJECTED = "REJECTED";

    @JsonIgnore
    public boolean isSupported() {
        return STATUS_SUPPORTED.equalsIgnoreCase(status);
    }

    @JsonIgnore
    public boolean isRejected() {
        return STATUS_REJECTED.equalsIgnoreCase(status);
    }
}
