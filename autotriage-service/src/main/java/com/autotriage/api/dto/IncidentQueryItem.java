package com.autotriage.api.dto;

import java.time.Instant;

public record IncidentQueryItem(
        String id,
        String service,
        String severity,
        String status,
        String alertName,
        String alertFingerprint,
        Instant detectedAt,
        Instant resolvedAt,
        int eventCount
) {}
