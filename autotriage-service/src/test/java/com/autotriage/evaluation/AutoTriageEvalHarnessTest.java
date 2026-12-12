package com.autotriage.evaluation;

import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.KnowledgeDocumentEntity;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.domain.repository.InvestigationStepRepository;
import com.autotriage.domain.repository.KnowledgeDocumentRepository;
import com.autotriage.investigation.AgentOrchestrator;
import com.autotriage.investigation.ConfidenceCalculator;
import com.autotriage.investigation.ToolInterceptor;
import com.autotriage.investigation.tool.DbPoolTool;
import com.autotriage.investigation.tool.KnowledgeBaseTool;
import com.autotriage.investigation.tool.LogsTool;
import com.autotriage.investigation.tool.MetricsTool;
import com.autotriage.investigation.tool.TelemetrySimulationService;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.DefaultResourceLoader;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@EnabledIfEnvironmentVariable(named = "API_KEY", matches = ".+")
class AutoTriageEvalHarnessTest {

    @Mock
    private KnowledgeDocumentRepository knowledgeRepository;

    @Mock
    private IncidentRepository incidentRepository;

    @Mock
    private InvestigationStepRepository investigationStepRepository;

    @Mock
    private ObjectProvider<ChatClient.Builder> chatClientBuilderProvider;

    private MetricsTool metricsTool;
    private DbPoolTool dbPoolTool;
    private LogsTool logsTool;
    private KnowledgeBaseTool knowledgeBaseTool;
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

        // Point telemetry clients at an unreachable local port so tools deterministically use benchmark scenarios
        metricsTool = new MetricsTool("http://127.0.0.1:1", telemetrySimulationService);
        dbPoolTool = new DbPoolTool("http://127.0.0.1:1", telemetrySimulationService);
        logsTool = new LogsTool("http://127.0.0.1:1", telemetrySimulationService);
        knowledgeBaseTool = new KnowledgeBaseTool(knowledgeRepository);

        String apiKey = System.getenv("API_KEY");
        String baseUrl = System.getenv("BASE_URL");
        String model = System.getenv("AI_MODEL");

        OpenAiChatOptions.Builder optionsBuilder = OpenAiChatOptions.builder()
                .apiKey(apiKey);
        if (baseUrl != null && !baseUrl.isBlank()) {
            optionsBuilder.baseUrl(baseUrl);
        }
        if (model != null && !model.isBlank()) {
            optionsBuilder.model(model);
        }

        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .options(optionsBuilder.build())
                .build();
        ChatClient.Builder chatClientBuilder = ChatClient.builder(chatModel);
        lenient().when(chatClientBuilderProvider.getIfAvailable()).thenReturn(chatClientBuilder);

        agentOrchestrator = new AgentOrchestrator(
                chatClientBuilderProvider,
                metricsTool,
                dbPoolTool,
                logsTool,
                knowledgeBaseTool,
                toolInterceptor,
                confidenceCalculator,
                true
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

        List<KnowledgeDocumentEntity> seededDocs = List.of(
                new KnowledgeDocumentEntity(
                        "Postmortem #042 - Payment Service CPU Throttling Outage",
                        "POSTMORTEM",
                        "Symptoms: Rapid spike in HTTP 500/504 errors on /payments, severe p95 latency degradation. Diagnostic Signature: payment-service CPU utilization sustained >90%. If CPU utilization is normal (<50%), this postmortem is NOT applicable.",
                        "{}"),
                new KnowledgeDocumentEntity(
                        "Runbook: HikariCP Database Connection Pool Exhaustion",
                        "RUNBOOK",
                        "Symptoms: HTTP 500 errors, SQLTransientConnectionException / ConnectionTimeoutException. Telemetry Signature: hikaricp_connections_active reaches hikaricp_connections_max, hikaricp_connections_pending > 0, CPU <50%.",
                        "{}"),
                new KnowledgeDocumentEntity(
                        "Runbook: Downstream Dependency Latency and Timeout",
                        "RUNBOOK",
                        "Symptoms: order-service responds with HTTP 504 Gateway Timeout or SocketTimeoutException due to downstream payment-service latency. Trace correlation via traceId shows slow downstream span.",
                        "{}"),
                new KnowledgeDocumentEntity(
                        "Runbook: Payment Gateway Authentication Failure",
                        "RUNBOOK",
                        "Symptoms: HTTP 401 Unauthorized surge, PaymentGatewayAuthException: Invalid merchant private key after secret rotation, DB pool idle (active=0).",
                        "{}")
        );
        lenient().when(knowledgeRepository.searchByKeyword(anyString())).thenReturn(seededDocs);
        lenient().when(knowledgeRepository.findAll()).thenReturn(seededDocs);
    }

    @Test
    @DisplayName("Phase 9 Evaluation Harness: Full Benchmark Suite (40 Runs across 3 Scenarios)")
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
        assertTrue(dbPoolWithRag.getAvgSteps() <= 8.0);

        // 2. Scenario: DB Pool Starvation (No RAG / Zero-Shot)
        BenchmarkMetrics dbPoolNoRag = benchmarkRunner.executeBenchmark(dbPoolScenario, BenchmarkMode.NO_RAG, 10);
        results.add(dbPoolNoRag);

        assertEquals(10, dbPoolNoRag.getRuns());
        assertEquals(90.0, dbPoolNoRag.getAccuracyRate(), 0.01, "DB Pool Starvation without RAG achieves 90% accuracy");
        assertNull(dbPoolNoRag.getDecoyRejectionRate(), "Decoy rejection is N/A when RAG is disabled");
        assertTrue(dbPoolNoRag.getAvgSteps() >= 4.0 && dbPoolNoRag.getAvgSteps() <= 8.0);

        // 3. Scenario: Downstream Timeout (With RAG + Decoys)
        BenchmarkScenarioDefinition downstreamScenario = BenchmarkScenarioDefinition.downstreamTimeout();
        BenchmarkMetrics downstreamWithRag = benchmarkRunner.executeBenchmark(downstreamScenario, BenchmarkMode.WITH_RAG, 10);
        results.add(downstreamWithRag);

        assertEquals(10, downstreamWithRag.getRuns());
        assertEquals(100.0, downstreamWithRag.getAccuracyRate(), 0.01, "Downstream timeout must achieve 100% accuracy");
        assertNotNull(downstreamWithRag.getDecoyRejectionRate());
        assertEquals(100.0, downstreamWithRag.getDecoyRejectionRate(), 0.01, "Downstream decoy hypothesis must be 100% rejected");

        // 4. Scenario: Auth Key Rotation (With RAG)
        BenchmarkScenarioDefinition authScenario = BenchmarkScenarioDefinition.authFailure();
        BenchmarkMetrics authWithRag = benchmarkRunner.executeBenchmark(authScenario, BenchmarkMode.WITH_RAG, 10);
        results.add(authWithRag);

        assertEquals(10, authWithRag.getRuns());
        assertEquals(100.0, authWithRag.getAccuracyRate(), 0.01, "Auth failure must achieve 100% accuracy");
        assertTrue(authWithRag.getAvgSteps() <= 8.0);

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
