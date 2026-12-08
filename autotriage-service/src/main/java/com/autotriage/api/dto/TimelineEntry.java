package com.autotriage.api.dto;

import java.time.Instant;

public record TimelineEntry(
        String entryType,
        Instant timestamp,
        String title,
        String details,
        Integer stepNumber,
        String toolInput,
        String toolOutput
) {}
