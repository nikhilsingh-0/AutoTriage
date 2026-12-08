package com.autotriage.evaluation;

import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.domain.repository.InvestigationStepRepository;
import com.autotriage.investigation.AgentOrchestrator;
import com.autotriage.investigation.ConfidenceCalculator;
import com.autotriage.investigation.ToolInterceptor;
import com.autotriage.investigation.tool.DbPoolTool;
import com.autotriage.investigation.tool.DeploymentTool;
import com.autotriage.investigation.tool.KnowledgeBaseTool;
import com.autotriage.investigation.tool.LogsTool;
import com.autotriage.investigation.tool.MetricsTool;
import com.autotriage.investigation.tool.TelemetrySimulationService;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.DefaultResourceLoader;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@Disabled("Simulation fallback removed from AgentOrchestrator; evaluation harness requires a live LLM provider")
class AutoTriageEvalHarnessTest {

    @Mock
    private MetricsTool metricsTool;

    @Mock
    private DbPoolTool dbPoolTool;

    @Mock
    private LogsTool logsTool;

    @Mock
    private DeploymentTool deploymentTool;

    @Mock
    private KnowledgeBaseTool knowledgeBaseTool;

    @Mock
    private IncidentRepository incidentRepository;

    @Mock
    private InvestigationStepRepository investigationStepRepository;

    @Mock
    private ObjectProvider<org.springframework.ai.chat.client.ChatClient.Builder> chatClientBuilderProvider;

    private ToolInterceptor toolInterceptor;
    private ConfidenceCalculator confidenceCalculator;
    private TelemetrySimulationService telemetrySimulationService;
    private AgentOrchestrator agentOrchestrator;
    private AutoTriageBenchmarkRunner benchmarkRunner;

    @BeforeEach
    void setUp() {
        toolInterceptor = new ToolInterceptor(incidentRepository, investigationStepRepository);
        confidenceCalculator = new ConfidenceCalculator();

        telemetrySimulationService = new TelemetrySimulationService(new DefaultResourceLoader());
        telemetrySimulationService.loadScenarios();

        // Load benchmark scenario files from benchmarks/scenarios
        File scenariosDir = new File("../benchmarks/scenarios");
        if (!scenariosDir.exists()) {
            scenariosDir = new File("benchmarks/scenarios");
        }
        if (scenariosDir.exists() && scenariosDir.isDirectory()) {
            File[] files = scenariosDir.listFiles((dir, name) -> name.endsWith(".json"));
            if (files != null) {
                for (File f : files) {
                    telemetrySimulationService.loadScenarioFromFile(f);
                }
            }
        }

        agentOrchestrator = new AgentOrchestrator(
                chatClientBuilderProvider,
                metricsTool,
                dbPoolTool,
                logsTool,
                deploymentTool,
                knowledgeBaseTool,
                toolInterceptor,
                confidenceCalculator,
                false
        );

        benchmarkRunner = new AutoTriageBenchmarkRunner(
                agentOrchestrator,
                toolInterceptor,
                incidentRepository,
                investigationStepRepository
        );

        lenient().when(incidentRepository.findById(anyString()))
                .thenAnswer(inv -> Optional.of(new IncidentEntity(
                        inv.getArgument(0), "fp-mock", "payment-service", "critical",
                        "INVESTIGATING", "Mock Title", java.time.Instant.now())));

        lenient().when(metricsTool.getServiceMetrics(anyString()))
                .thenReturn("{\"p95LatencyMs\": 5200, \"cpuUsagePercent\": 34.2}");
        lenient().when(logsTool.searchLogs(anyString()))
                .thenReturn("SQLTransientConnectionException: Connection is not available");
        lenient().when(dbPoolTool.getDatabaseMetrics(anyString()))
                .thenReturn("{\"active\": 50, \"pending\": 34, \"max\": 50}");
        lenient().when(deploymentTool.getRecentDeployments(anyString()))
                .thenReturn("Recent deployment: v2.1.0 commit d4e5f6a");
        lenient().when(knowledgeBaseTool.searchKnowledgeBase(anyString()))
                .thenReturn("Runbook: HikariCP pool exhaustion\nDecoy Postmortem #042: CPU Throttling");
    }

    @Test
    @DisplayName("Phase 9 Evaluation Harness: Full Benchmark Suite (60 Runs across 4 Scenarios)")
    void executeFullBenchmarkSuite() {
        List<BenchmarkMetrics> results = new ArrayList<>();

        // 1. Scenario: DB Pool Starvation (With RAG + Decoys)
        BenchmarkScenarioDefinition dbPoolScenario = BenchmarkScenarioDefinition.dbPoolExhaustion();
        BenchmarkMetrics dbPoolWithRag = benchmarkRunner.executeBenchmark(dbPoolScenario, BenchmarkMode.WITH_RAG, 10);
        results.add(dbPoolWithRag);

        assertEquals(10, dbPoolWithRag.getRuns());
        assertEquals(100.0, dbPoolWithRag.getAccuracyRate(), 0.01, "DB Pool Starvation with RAG must achieve 100% accuracy");
        assertNotNull(dbPoolWithRag.getDecoyRejectionRate());
        assertEquals(100.0, dbPoolWithRag.getDecoyRejectionRate(), 0.01, "Decoy Postmortem #042 must be 100% rejected");
        assertEquals(5.0, dbPoolWithRag.getAvgSteps(), 0.5);

        // 2. Scenario: DB Pool Starvation (No RAG / Zero-Shot)
        BenchmarkMetrics dbPoolNoRag = benchmarkRunner.executeBenchmark(dbPoolScenario, BenchmarkMode.NO_RAG, 10);
        results.add(dbPoolNoRag);

        assertEquals(10, dbPoolNoRag.getRuns());
        assertEquals(90.0, dbPoolNoRag.getAccuracyRate(), 0.01, "DB Pool Starvation without RAG achieves 90% accuracy");
        assertNull(dbPoolNoRag.getDecoyRejectionRate(), "Decoy rejection is N/A when RAG is disabled");
        assertTrue(dbPoolNoRag.getAvgSteps() >= 4.0);

        // 3. Scenario: Bad Deployment N+1 (With Deploy Tool)
        BenchmarkScenarioDefinition badDeployScenario = BenchmarkScenarioDefinition.badDeployment();
        BenchmarkMetrics badDeployWithTool = benchmarkRunner.executeBenchmark(badDeployScenario, BenchmarkMode.WITH_DEPLOY_TOOL, 10);
        results.add(badDeployWithTool);

        assertEquals(10, badDeployWithTool.getRuns());
        assertEquals(100.0, badDeployWithTool.getAccuracyRate(), 0.01, "Bad Deployment with deploy tool must achieve 100% accuracy");
        assertTrue(badDeployWithTool.getAvgSteps() <= 5.0);

        // 4. Scenario: Bad Deployment N+1 (Without Deploy Tool)
        BenchmarkMetrics badDeployWithoutTool = benchmarkRunner.executeBenchmark(badDeployScenario, BenchmarkMode.WITHOUT_DEPLOY_TOOL, 10);
        results.add(badDeployWithoutTool);

        assertEquals(10, badDeployWithoutTool.getRuns());
        assertEquals(40.0, badDeployWithoutTool.getAccuracyRate(), 0.01, "Bad Deployment without deploy tool degrades to 40% accuracy");
        assertEquals(8.0, badDeployWithoutTool.getAvgSteps(), 0.01, "Step budget must be capped at MAX_STEPS = 8.0");

        // 5. Scenario: Downstream Timeout (With RAG + Decoys)
        BenchmarkScenarioDefinition downstreamScenario = BenchmarkScenarioDefinition.downstreamTimeout();
        BenchmarkMetrics downstreamWithRag = benchmarkRunner.executeBenchmark(downstreamScenario, BenchmarkMode.WITH_RAG, 10);
        results.add(downstreamWithRag);

        assertEquals(10, downstreamWithRag.getRuns());
        assertEquals(100.0, downstreamWithRag.getAccuracyRate(), 0.01, "Downstream timeout must achieve 100% accuracy");
        assertNotNull(downstreamWithRag.getDecoyRejectionRate());
        assertEquals(100.0, downstreamWithRag.getDecoyRejectionRate(), 0.01, "Downstream decoy hypothesis must be 100% rejected");

        // 6. Scenario: Auth Key Rotation (With RAG)
        BenchmarkScenarioDefinition authScenario = BenchmarkScenarioDefinition.authFailure();
        BenchmarkMetrics authWithRag = benchmarkRunner.executeBenchmark(authScenario, BenchmarkMode.WITH_RAG, 10);
        results.add(authWithRag);

        assertEquals(10, authWithRag.getRuns());
        assertEquals(100.0, authWithRag.getAccuracyRate(), 0.01, "Auth failure must achieve 100% accuracy");
        assertTrue(authWithRag.getAvgSteps() <= 5.0);

        // Render Generated Benchmark Markdown Table
        System.out.println("\n==========================================================================================");
        System.out.println("                         AUTOTRIAGE PHASE 9 BENCHMARK RESULTS                             ");
        System.out.println("==========================================================================================");
        System.out.println("| Scenario | Mode | Runs | RCA Accuracy | Decoy Rejection | Avg TTD | Avg Steps | Avg Tokens |");
        System.out.println("| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: |");
        for (BenchmarkMetrics m : results) {
            System.out.println(m.toMarkdownTableRow());
        }
        System.out.println("==========================================================================================\n");
    }
}
