package com.autotriage.messaging;

import com.autotriage.ingestion.AlertIngestionService.IncidentDetectedDomainEvent;
import com.autotriage.messaging.event.IncidentDetectedEvent;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KafkaEventProducerTest {

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    private KafkaEventProducer producer;

    @BeforeEach
    void setUp() {
        producer = new KafkaEventProducer(kafkaTemplate, "incident.detected");
    }

    @Test
    @DisplayName("Publishes IncidentDetectedEvent with key matching incidentId")
    void publishesEventWithIncidentIdAsKey() {
        IncidentDetectedEvent event = new IncidentDetectedEvent(
                "AT-1024abcd", "payment-service", "HighHttpErrorRate", "critical", Instant.now(), 1);

        producer.publish(event);

        verify(kafkaTemplate).send(eq("incident.detected"), eq("AT-1024abcd"), eq(event));
    }

    @Test
    @DisplayName("Handles Kafka send exceptions gracefully without throwing")
    void handlesKafkaSendExceptionGracefully() {
        when(kafkaTemplate.send(anyString(), anyString(), any()))
                .thenThrow(new RuntimeException("Kafka broker unreachable"));

        IncidentDetectedEvent event = new IncidentDetectedEvent(
                "AT-1024abcd", "payment-service", "HighHttpErrorRate", "critical", Instant.now(), 1);

        // Should not throw exception; sweeper will recover later
        assertDoesNotThrow(() -> producer.publish(event));
    }

    @Test
    @DisplayName("Listens to IncidentDetectedDomainEvent and publishes to Kafka")
    void listensToDomainEventAndPublishes() {
        IncidentDetectedDomainEvent domainEvent = new IncidentDetectedDomainEvent(
                "AT-55556666", "order-service", "HighLatencyP95", "warning");

        producer.onIncidentDetected(domainEvent);

        ArgumentCaptor<IncidentDetectedEvent> captor = ArgumentCaptor.forClass(IncidentDetectedEvent.class);
        verify(kafkaTemplate).send(eq("incident.detected"), eq("AT-55556666"), captor.capture());

        IncidentDetectedEvent captured = captor.getValue();
        assertEquals("AT-55556666", captured.incidentId());
        assertEquals("order-service", captured.service());
        assertEquals("HighLatencyP95", captured.alertName());
        assertEquals("warning", captured.severity());
        assertEquals(1, captured.attempt());
    }
}
