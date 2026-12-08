package com.autotriage.investigation.tool;

import com.autotriage.domain.ServiceDeploymentEntity;
import com.autotriage.domain.repository.ServiceDeploymentRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DeploymentToolTest {

    @Mock
    private ServiceDeploymentRepository deploymentRepository;

    private DeploymentTool deploymentTool;

    @BeforeEach
    void setUp() {
        deploymentTool = new DeploymentTool(deploymentRepository);
    }

    @Test
    @DisplayName("Returns recent deployments when release occurred within 2-hour window")
    void returnsRecentDeploymentsWithinWindow() {
        ServiceDeploymentEntity deployment = new ServiceDeploymentEntity(
                "payment-service", "v2.1.0", Instant.now().minusSeconds(1800),
                "e4f5a6b", "Added batch transaction processing");

        when(deploymentRepository.findByServiceAndDeployedAtAfterOrderByDeployedAtDesc(
                eq("payment-service"), any(Instant.class)))
                .thenReturn(List.of(deployment));

        String result = deploymentTool.getRecentDeployments("payment-service");

        assertNotNull(result);
        assertTrue(result.contains("v2.1.0"));
        assertTrue(result.contains("e4f5a6b"));
        assertTrue(result.contains("Added batch transaction processing"));
    }

    @Test
    @DisplayName("Returns baseline deployment when no release in last 2 hours (rules out bad deploy)")
    void returnsBaselineDeploymentWhenNoRecentRelease() {
        ServiceDeploymentEntity baseline = new ServiceDeploymentEntity(
                "payment-service", "v2.0.4", Instant.now().minusSeconds(86400),
                "f8e7d6c", "Stable release");

        when(deploymentRepository.findByServiceAndDeployedAtAfterOrderByDeployedAtDesc(
                eq("payment-service"), any(Instant.class)))
                .thenReturn(List.of());

        when(deploymentRepository.findTop5ByServiceOrderByDeployedAtDesc("payment-service"))
                .thenReturn(List.of(baseline));

        String result = deploymentTool.getRecentDeployments("payment-service");

        assertNotNull(result);
        assertTrue(result.contains("No deployments within the last 2 hours"));
        assertTrue(result.contains("Baseline version: v2.0.4"));
    }

    @Test
    @DisplayName("Handles unknown service with no deployment history gracefully")
    void handlesUnknownService() {
        when(deploymentRepository.findByServiceAndDeployedAtAfterOrderByDeployedAtDesc(
                eq("unknown-svc"), any(Instant.class)))
                .thenReturn(List.of());

        when(deploymentRepository.findTop5ByServiceOrderByDeployedAtDesc("unknown-svc"))
                .thenReturn(List.of());

        String result = deploymentTool.getRecentDeployments("unknown-svc");

        assertTrue(result.contains("No deployment history found"));
    }
}
