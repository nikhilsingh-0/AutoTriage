package com.autotriage.messaging;

import com.autotriage.ingestion.AlertIngestionService.IncidentDetectedDomainEvent;
import com.autotriage.messaging.event.IncidentDetectedEvent;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Publishes {@link IncidentDetectedEvent} to Kafka topic {@code incident.detected}.
 * <p>
 * Listens to {@link IncidentDetectedDomainEvent} dispatched after the database
 * transaction commits. If broker connectivity is temporarily lost, errors are logged
 * and the incident will be swept and republished by {@code StaleIncidentSweeper}.
 */
@Component
public class KafkaEventProducer {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventProducer.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final String topic;

    public KafkaEventProducer(
            KafkaTemplate<String, Object> kafkaTemplate,
            @Value("${autotriage.kafka.topic:incident.detected}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onIncidentDetected(IncidentDetectedDomainEvent domainEvent) {
        IncidentDetectedEvent event = new IncidentDetectedEvent(
                domainEvent.incidentId(),
                domainEvent.service(),
                domainEvent.alertName(),
                domainEvent.severity(),
                Instant.now(),
                1
        );
        publish(event);
    }

    public void publish(IncidentDetectedEvent event) {
        try {
            log.info("event=publishing_incident_detected topic={} incidentId={} service={} attempt={}",
                    topic, event.incidentId(), event.service(), event.attempt());
            kafkaTemplate.send(topic, event.incidentId(), event);
        } catch (Exception ex) {
            log.error("event=kafka_publish_failed topic={} incidentId={} error={}. StaleIncidentSweeper will retry.",
                    topic, event.incidentId(), ex.getMessage());
        }
    }

    public String getTopic() {
        return topic;
    }
}
