package com.autotriage.api.dto;

import com.autotriage.investigation.model.Hypothesis;
import java.time.Instant;
import java.util.List;

public record DiagnosisDetailResponse(
        String incidentId,
        String probableRootCause,
        String confidence,
        String confidenceReasoning,
        String summary,
        List<Hypothesis> hypotheses,
        List<String> supportingEvidence,
        List<String> contradictingEvidence,
        List<String> recommendedActions,
        Instant createdAt
) {}
