package com.autotriage.simulator.payment.dto;

import java.time.Instant;
import java.util.Map;

public record ChaosStatusResponse(
        FailureMode activeScenario,
        String description,
        Instant activatedAt,
        Map<String, Object> details
) {
}
