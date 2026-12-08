package com.autotriage.scheduler;

import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.messaging.KafkaEventProducer;
import com.autotriage.messaging.event.IncidentDetectedEvent;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StaleIncidentSweeperTest {

    @Mock
    private IncidentRepository incidentRepository;

    @Mock
    private KafkaEventProducer kafkaEventProducer;

    private StaleIncidentSweeper sweeper;

    @BeforeEach
    void setUp() {
        sweeper = new StaleIncidentSweeper(incidentRepository, kafkaEventProducer, 30L);
    }

    @Test
    @DisplayName("Sweeper finds stranded DETECTED incidents older than 30s and republishes with attempt=2")
    void sweepsStaleDetectedIncidentsAndRepublishes() {
        Instant thirtyFiveSecondsAgo = Instant.now().minusSeconds(35);
        IncidentEntity stale1 = new IncidentEntity(
                "AT-stale-001", "fp-001", "payment-service", "critical",
                "DETECTED", "DbPoolExhaustion", thirtyFiveSecondsAgo);
        IncidentEntity stale2 = new IncidentEntity(
                "AT-stale-002", "fp-002", "order-service", "warning",
                "DETECTED", "HighLatencyP95", thirtyFiveSecondsAgo);

        when(incidentRepository.findByStatusAndCreatedAtBefore(eq("DETECTED"), any(Instant.class)))
                .thenReturn(List.of(stale1, stale2));

        sweeper.sweep();

        ArgumentCaptor<IncidentDetectedEvent> captor = ArgumentCaptor.forClass(IncidentDetectedEvent.class);
        verify(kafkaEventProducer, times(2)).publish(captor.capture());

        List<IncidentDetectedEvent> published = captor.getAllValues();
        assertEquals(2, published.size());

        assertEquals("AT-stale-001", published.get(0).incidentId());
        assertEquals("payment-service", published.get(0).service());
        assertEquals(2, published.get(0).attempt());

        assertEquals("AT-stale-002", published.get(1).incidentId());
        assertEquals("order-service", published.get(1).service());
        assertEquals(2, published.get(1).attempt());
    }

    @Test
    @DisplayName("Sweeper does nothing when no stale incidents are found")
    void doesNothingWhenNoStaleIncidents() {
        when(incidentRepository.findByStatusAndCreatedAtBefore(eq("DETECTED"), any(Instant.class)))
                .thenReturn(List.of());

        sweeper.sweep();

        verify(kafkaEventProducer, never()).publish(any());
    }
}
