package com.autotriage.investigation.tool;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MetricsToolTest {

    @Mock
    private TelemetrySimulationService simulationService;

    private MetricsTool metricsTool;

    @BeforeEach
    void setUp() {
        // Point to an invalid port to trigger fallback to simulation
        metricsTool = new MetricsTool("http://localhost:59999", simulationService);
    }

    @Test
    @DisplayName("Falls back to simulation service when live Prometheus is unreachable")
    void fallsBackToSimulationWhenUnreachable() {
        when(simulationService.getMetricsForService("payment-service"))
                .thenReturn("{\"errorRate\": \"0.15\", \"p95Latency\": \"3500ms\", \"cpuUsage\": \"34%\"}");

        String result = metricsTool.getServiceMetrics("payment-service");

        assertNotNull(result);
        assertTrue(result.contains("0.15"));
        verify(simulationService).getMetricsForService("payment-service");
    }
}
