package com.autotriage.simulator.order.dto;

import java.util.UUID;

public record PaymentResponse(UUID id, UUID orderId, String status) {
}
