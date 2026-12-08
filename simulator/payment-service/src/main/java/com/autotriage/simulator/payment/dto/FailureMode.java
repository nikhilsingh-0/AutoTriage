package com.autotriage.simulator.payment.dto;

public enum FailureMode {
    NORMAL,
    DB_POOL_EXHAUSTION,
    BAD_DEPLOY_REGRESSION,
    DOWNSTREAM_TIMEOUT,
    AUTH_CONFIG_ROTATION_FAULT,
    PAYMENT_SLOW,
    PAYMENT_ERRORS,
    INVENTORY_DOWN
}
