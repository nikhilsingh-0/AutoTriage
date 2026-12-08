package com.autotriage.investigation.model;

import java.util.List;

public record StructuredDiagnosis(
        String incidentId,
        String affectedService,
        String probableRootCause,
        String confidence,
        String confidenceReasoning,
        String summary,
        List<Hypothesis> hypotheses,
        List<String> supportingEvidence,
        List<String> contradictingEvidence,
        List<String> recommendedActions
) {
    public StructuredDiagnosis {
        hypotheses = hypotheses != null ? List.copyOf(hypotheses) : List.of();
        supportingEvidence = supportingEvidence != null ? List.copyOf(supportingEvidence) : List.of();
        contradictingEvidence = contradictingEvidence != null ? List.copyOf(contradictingEvidence) : List.of();
        recommendedActions = recommendedActions != null ? List.copyOf(recommendedActions) : List.of();
    }
}
