package com.autotriage.simulator.payment.repository;

import java.util.UUID;

import com.autotriage.simulator.payment.entity.PaymentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<PaymentEntity, UUID> {
}
