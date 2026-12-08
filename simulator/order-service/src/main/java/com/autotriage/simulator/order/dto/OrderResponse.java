package com.autotriage.simulator.order.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        String productId,
        int quantity,
        BigDecimal amount,
        String status,
        UUID paymentId,
        Instant createdAt
) {
}
