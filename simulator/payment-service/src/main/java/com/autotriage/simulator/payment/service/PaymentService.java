package com.autotriage.simulator.payment.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.autotriage.simulator.payment.FailureModeState;
import com.autotriage.simulator.payment.dto.FailureMode;
import com.autotriage.simulator.payment.dto.PaymentRequest;
import com.autotriage.simulator.payment.dto.PaymentResponse;
import com.autotriage.simulator.payment.entity.PaymentEntity;
import com.autotriage.simulator.payment.exception.PaymentGatewayAuthException;
import com.autotriage.simulator.payment.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository paymentRepository;
    private final FailureModeState failureModeState;
    private final Duration slowDelay;

    public PaymentService(PaymentRepository paymentRepository,
                   FailureModeState failureModeState,
                   @Value("${simulator.payment-slow-delay:2s}") Duration slowDelay) {
        this.paymentRepository = paymentRepository;
        this.failureModeState = failureModeState;
        this.slowDelay = slowDelay;
    }

    @Transactional
    public PaymentResponse createPayment(PaymentRequest request) {
        FailureMode currentMode = failureModeState.currentMode();

        // 1. Scenario: AUTH_CONFIG_ROTATION_FAULT
        if (currentMode == FailureMode.AUTH_CONFIG_ROTATION_FAULT) {
            log.error("Payment authorization failed: PaymentGatewayAuthException: Invalid merchant private key for merchantId=M-94827");
            throw new PaymentGatewayAuthException("Invalid merchant private key");
        }

        // 2. Scenario: DOWNSTREAM_TIMEOUT
        if (currentMode == FailureMode.DOWNSTREAM_TIMEOUT) {
            log.warn("DOWNSTREAM_TIMEOUT active: injecting 5000ms delay in payment fulfillment");
            sleep(Duration.ofMillis(5000));
        }

        // 3. Scenario: BAD_DEPLOY_REGRESSION (Unindexed N+1 query loop with elevated latency ~3200ms)
        if (currentMode == FailureMode.BAD_DEPLOY_REGRESSION) {
            log.warn("BAD_DEPLOY_REGRESSION active: executing unindexed N+1 customer transaction audit verification on v2.1.0");
            try {
                for (int i = 0; i < 5; i++) {
                    paymentRepository.count();
                }
            } catch (Exception ignored) {
            }
            sleep(Duration.ofMillis(3200));
        }

        // 4. Legacy simulation modes
        if (currentMode == FailureMode.PAYMENT_SLOW) {
            sleep(slowDelay);
        }
        if (failureModeState.shouldFailPayment()) {
            log.warn("event=payment_failed_injected orderId={}", request.orderId());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Injected payment failure");
        }

        // 5. Standard Payment Processing (Under DB_POOL_EXHAUSTION, this will block and throw SQLTransientConnectionException)
        PaymentEntity payment = new PaymentEntity(UUID.randomUUID(), request.orderId(), request.amount(), "AUTHORIZED", Instant.now());
        PaymentEntity saved = paymentRepository.save(payment);
        log.info("event=payment_authorized paymentId={} orderId={}", saved.getId(), saved.getOrderId());
        return new PaymentResponse(saved.getId(), saved.getOrderId(), saved.getAmount(), saved.getStatus(), saved.getCreatedAt());
    }

    private void sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Payment delay interrupted", exception);
        }
    }
}
