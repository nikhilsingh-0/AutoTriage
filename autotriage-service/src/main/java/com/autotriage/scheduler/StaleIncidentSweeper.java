package com.autotriage.scheduler;

import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.messaging.KafkaEventProducer;
import com.autotriage.messaging.event.IncidentDetectedEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Scheduled background task that implements the Dual-Write Backup Strategy.
 * <p>
 * Sweeps stranded incidents left in {@code DETECTED} state due to dual-write failures.
 * <p>
 * Per Section 6:
 * Runs periodically (default every 15s) and queries for incidents with
 * {@code status = 'DETECTED'} older than 30 seconds, republishing them
 * to Kafka with an incremented delivery attempt counter.
 */
@Component
@ConditionalOnProperty(name = "autotriage.sweeper.enabled", havingValue = "true", matchIfMissing = true)
public class StaleIncidentSweeper {

    private static final Logger log = LoggerFactory.getLogger(StaleIncidentSweeper.class);

    private final IncidentRepository incidentRepository;
    private final KafkaEventProducer kafkaEventProducer;
    private final Duration staleThreshold;

    public StaleIncidentSweeper(
            IncidentRepository incidentRepository,
            KafkaEventProducer kafkaEventProducer,
            @Value("${autotriage.sweeper.stale-threshold-seconds:30}") long staleThresholdSeconds) {
        this.incidentRepository = incidentRepository;
        this.kafkaEventProducer = kafkaEventProducer;
        this.staleThreshold = Duration.ofSeconds(staleThresholdSeconds);
    }

    @Scheduled(fixedDelayString = "${autotriage.sweeper.fixed-delay-ms:15000}")
    @Transactional
    public void sweep() {
        Instant cutoffTime = Instant.now().minus(staleThreshold);
        List<IncidentEntity> stranded = incidentRepository.findByStatusAndCreatedAtBefore("DETECTED", cutoffTime);

        if (stranded.isEmpty()) {
            return;
        }

        log.info("event=sweeper_run stranded_count={}", stranded.size());

        for (IncidentEntity incident : stranded) {
            log.warn("event=stranded_incident_detected incidentId={} currentStatus={} service={} alertName={} createdAt={} ageSeconds={}",
                    incident.getId(), incident.getStatus(), incident.getService(), incident.getTitle(),
                    incident.getCreatedAt(), Duration.between(incident.getCreatedAt(), Instant.now()).toSeconds());

            IncidentDetectedEvent event = new IncidentDetectedEvent(
                    incident.getId(),
                    incident.getService(),
                    incident.getTitle(),
                    incident.getSeverity(),
                    incident.getDetectedAt(),
                    2 // attempt = 2 (sweeper recovery)
            );

            kafkaEventProducer.publish(event);
            log.info("event=stranded_incident_republished incidentId={} currentStatus={} service={} alertName={}",
                    incident.getId(), incident.getStatus(), incident.getService(), incident.getTitle());
        }
    }
}
