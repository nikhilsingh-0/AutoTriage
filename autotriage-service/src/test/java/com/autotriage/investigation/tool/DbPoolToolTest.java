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
class DbPoolToolTest {

    @Mock
    private TelemetrySimulationService simulationService;

    private DbPoolTool dbPoolTool;

    @BeforeEach
    void setUp() {
        dbPoolTool = new DbPoolTool("http://localhost:59999", simulationService);
    }

    @Test
    @DisplayName("Falls back to simulation service when live Prometheus DB pool is unreachable")
    void fallsBackToSimulationWhenUnreachable() {
        when(simulationService.getDatabaseMetricsForService("payment-service"))
                .thenReturn("{\"activeConnections\": 10, \"maxConnections\": 10, \"pendingThreads\": 18}");

        String result = dbPoolTool.getDatabaseMetrics("payment-service");

        assertNotNull(result);
        assertTrue(result.contains("activeConnections"));
        assertTrue(result.contains("pendingThreads"));
        verify(simulationService).getDatabaseMetricsForService("payment-service");
    }
}
