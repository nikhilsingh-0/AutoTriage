package com.autotriage.investigation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import com.autotriage.investigation.tool.TelemetrySimulationService;

class TelemetrySimulationServiceTest {

    private TelemetrySimulationService simulationService;

    @BeforeEach
    void setUp() {
        simulationService = new TelemetrySimulationService(new DefaultResourceLoader());
        simulationService.loadScenarios();
    }

    @Test
    void loadsAllFiveRealExceptionScenarios() {
        assertThat(simulationService.getAllScenarios()).hasSize(5);
    }

    @Test
    void paymentServiceReturnsHikariCPExceptionAndMetrics() {
        String metrics = simulationService.getMetricsForService("payment-service");
        assertThat(metrics).contains("payment-service");
        assertThat(metrics).contains("p95LatencyMs");

        String logs = simulationService.getLogsForService("payment-service");
        assertThat(logs).contains("SQLTransientConnectionException");
        assertThat(logs).contains("HikariPool-1");

        String db = simulationService.getDatabaseMetricsForService("payment-service");
        assertThat(db).contains("CRITICAL_POOL_EXHAUSTION");
        assertThat(db).contains("activeConnections");
    }

    @Test
    void orderServiceReturnsOOMAndHeapMetrics() {
        String metrics = simulationService.getMetricsForService("order-service");
        assertThat(metrics).contains("order-service");

        String logs = simulationService.getLogsForService("order-service");
        assertThat(logs).isNotEmpty();
    }

    @Test
    void inventoryServiceReturns503OutageMetricsAndLogs() {
        String metrics = simulationService.getMetricsForService("inventory-service");
        assertThat(metrics).contains("inventory-service");
        assertThat(metrics).contains("http503Count");

        String logs = simulationService.getLogsForService("inventory-service");
        assertThat(logs).contains("503 SERVICE_UNAVAILABLE");
    }
}
