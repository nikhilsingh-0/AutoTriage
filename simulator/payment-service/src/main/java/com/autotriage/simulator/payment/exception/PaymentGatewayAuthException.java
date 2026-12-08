package com.autotriage.simulator.payment.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
public class PaymentGatewayAuthException extends RuntimeException {

    public PaymentGatewayAuthException(String message) {
        super(message);
    }
}
