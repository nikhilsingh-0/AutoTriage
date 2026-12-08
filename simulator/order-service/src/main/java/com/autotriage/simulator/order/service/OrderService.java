package com.autotriage.simulator.order.service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.autotriage.simulator.order.dto.CreateOrderRequest;
import com.autotriage.simulator.order.dto.OrderResponse;
import com.autotriage.simulator.order.dto.PaymentRequest;
import com.autotriage.simulator.order.dto.PaymentResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final RestClient paymentRestClient;
    private final Map<UUID, OrderResponse> orders = new ConcurrentHashMap<>();

    public OrderService(@Qualifier("paymentRestClient") RestClient paymentRestClient) {
        this.paymentRestClient = paymentRestClient;
    }

    public OrderResponse createOrder(CreateOrderRequest request) {
        UUID orderId = UUID.randomUUID();

        PaymentResponse payment = paymentRestClient.post()
                .uri("/payments")
                .body(new PaymentRequest(orderId, request.amount()))
                .retrieve()
                .onStatus(HttpStatusCode::isError, (httpRequest, response) -> {
                    log.error("Payment request failed with status {}", response.getStatusCode());
                    throw new ResponseStatusException(response.getStatusCode(), "Payment service rejected request");
                })
                .body(PaymentResponse.class);

        UUID paymentId = payment != null ? payment.id() : null;
        OrderResponse order = new OrderResponse(orderId, request.productId(), request.quantity(), request.amount(), "CREATED", paymentId, Instant.now());
        orders.put(orderId, order);
        log.info("event=order_created orderId={} productId={} paymentId={}", order.id(), order.productId(), order.paymentId());
        return order;
    }

    public OrderResponse getOrder(UUID id) {
        OrderResponse order = orders.get(id);
        if (order == null) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Order not found");
        }
        return order;
    }
}
