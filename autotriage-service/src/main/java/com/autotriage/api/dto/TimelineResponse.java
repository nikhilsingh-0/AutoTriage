package com.autotriage.api.dto;

import java.time.Instant;
import java.util.List;

public record TimelineResponse(
        String incidentId,
        String service,
        String severity,
        String status,
        String alertName,
        Instant detectedAt,
        Instant resolvedAt,
        int totalSteps,
        int totalEvents,
        List<TimelineEntry> timeline
) {}
