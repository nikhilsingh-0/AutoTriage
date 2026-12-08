package com.autotriage.investigation;

import com.autotriage.domain.IncidentEntity;
import com.autotriage.domain.repository.IncidentRepository;
import com.autotriage.domain.repository.InvestigationStepRepository;
import com.autotriage.investigation.AgentOrchestrator.RawAgentDiagnosis;
import com.autotriage.investigation.model.Hypothesis;
import com.autotriage.investigation.model.StructuredDiagnosis;
import com.autotriage.investigation.tool.DbPoolTool;
import com.autotriage.investigation.tool.DeploymentTool;
import com.autotriage.investigation.tool.KnowledgeBaseTool;
import com.autotriage.investigation.tool.LogsTool;
import com.autotriage.investigation.tool.MetricsTool;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AgentOrchestratorTest {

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
    private ObjectProvider<ChatClient.Builder> chatClientBuilderProvider;

    private ToolInterceptor toolInterceptor;
    private ConfidenceCalculator confidenceCalculator;
    private AgentOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        toolInterceptor = new ToolInterceptor(incidentRepository, investigationStepRepository);
        confidenceCalculator = new ConfidenceCalculator();

        orchestrator = new AgentOrchestrator(
                chatClientBuilderProvider,
                metricsTool,
                dbPoolTool,
                logsTool,
                deploymentTool,
                knowledgeBaseTool,
                toolInterceptor,
                confidenceCalculator,
                true
        );
    }

    @Test
    @DisplayName("AI Investigation: exposes both LogsTool callbacks, computes HIGH confidence, and rejects Decoy Postmortem #042")
    void investigatesDbPoolExhaustionViaChatClientAndRejectsDecoy() {
        IncidentEntity incident = new IncidentEntity(
                "AT-orch-001", "fp-pool", "payment-service", "critical",
                "INVESTIGATING", "Payment database connection acquisition timeout", Instant.now());
        when(incidentRepository.findById("AT-orch-001")).thenReturn(Optional.of(incident));
        lenient().when(metricsTool.getServiceMetrics("payment-service"))
                .thenReturn("{\"p95LatencyMs\": 5200, \"cpuUsagePercent\": 34.2}");
        lenient().when(dbPoolTool.getDatabaseMetrics("payment-service"))
                .thenReturn("{\"active\": 10, \"pending\": 18, \"max\": 10}");
        lenient().when(logsTool.searchLogs("payment-service"))
                .thenReturn("ConnectionTimeoutException on HikariPool-1");
        lenient().when(logsTool.searchLogsByTraceId(anyString()))
                .thenReturn("ConnectionTimeoutException on HikariPool-1");
        lenient().when(deploymentTool.getRecentDeployments("payment-service"))
                .thenReturn("{\"recentDeployments\": []}");
        lenient().when(knowledgeBaseTool.searchKnowledgeBase(anyString()))
                .thenReturn("Runbook: HikariCP pool exhaustion\nDecoy Postmortem #042: CPU Throttling");

        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        ChatClient chatClient = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec callResponseSpec = mock(ChatClient.CallResponseSpec.class);

        List<String> registeredToolNames = new ArrayList<>();

        when(chatClientBuilderProvider.getIfAvailable()).thenReturn(builder);
        when(builder.defaultSystem(anyString())).thenReturn(builder);
        when(builder.build()).thenReturn(chatClient);
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.tools(any(Object[].class))).thenAnswer(inv -> {
            String toolArgs = "{\"serviceName\":\"payment-service\",\"queryOrService\":\"payment-service\",\"traceId\":\"trace-123\",\"query\":\"payment-service\"}";
            for (Object arg : inv.getArguments()) {
                if (arg instanceof ToolCallback callback) {
                    registeredToolNames.add(callback.getToolDefinition().name());
                    callback.call(toolArgs);
                } else if (arg instanceof Object[] nested) {
                    for (Object item : nested) {
                        if (item instanceof ToolCallback callback) {
                            registeredToolNames.add(callback.getToolDefinition().name());
                            callback.call(toolArgs);
                        }
                    }
                }
            }
            return requestSpec;
        });
        when(requestSpec.call()).thenReturn(callResponseSpec);
        when(callResponseSpec.entity(RawAgentDiagnosis.class)).thenReturn(new RawAgentDiagnosis(
                "HikariCP Database Connection Pool Exhaustion",
                "Payment service connection starvation while CPU remains healthy.",
                List.of(
                        new Hypothesis("Host CPU saturation (Historical Incident #042)", "REJECTED",
                                "Prometheus reports CPU utilization at 34.2%."),
                        new Hypothesis("HikariCP database connection pool exhaustion", "SUPPORTED",
                                "Active=10/10, pending=18; logs show ConnectionTimeoutException.")
                ),
                List.of(
                        "HikariCP pool active connections reached limit (10/10, pending=18)",
                        "Loki logs confirmed ConnectionTimeoutException on /payments"
                ),
                List.of("CPU usage normal at 34.2% (contradicts historical postmortem #042)"),
                List.of("Inspect payment_db active locks and slow queries")
        ));

        StructuredDiagnosis diagnosis = orchestrator.investigate(
                "AT-orch-001",
                "payment-service",
                "Payment database connection acquisition timeout",
                "critical"
        );

        assertNotNull(diagnosis);
        assertEquals("AT-orch-001", diagnosis.incidentId());
        assertEquals("payment-service", diagnosis.affectedService());
        assertEquals("HikariCP Database Connection Pool Exhaustion", diagnosis.probableRootCause());
        assertEquals(ConfidenceCalculator.HIGH, diagnosis.confidence());
        assertTrue(diagnosis.confidenceReasoning().contains("Corroborated by"));
        assertTrue(diagnosis.confidenceReasoning().contains("Decoy hypothesis successfully rejected"));

        assertTrue(registeredToolNames.contains("searchLogs"), "searchLogs tool must be registered");
        assertTrue(registeredToolNames.contains("searchLogsByTraceId"), "searchLogsByTraceId tool must be registered");
        assertEquals(6, registeredToolNames.size());

        verify(investigationStepRepository, times(6)).save(any());
        assertEquals(6, toolInterceptor.getStepCount("AT-orch-001"));
    }

    @Test
    @DisplayName("Returns INCONCLUSIVE diagnosis when AI is disabled or ChatClient is unavailable")
    void returnsInconclusiveWhenAiUnavailable() {
        when(chatClientBuilderProvider.getIfAvailable()).thenReturn(null);

        StructuredDiagnosis diagnosis = orchestrator.investigate(
                "AT-orch-002",
                "payment-service",
                "Payment database connection acquisition timeout",
                "critical"
        );

        assertNotNull(diagnosis);
        assertEquals("AT-orch-002", diagnosis.incidentId());
        assertEquals("payment-service", diagnosis.affectedService());
        assertEquals(ConfidenceCalculator.INCONCLUSIVE, diagnosis.confidence());
        assertTrue(diagnosis.hypotheses().isEmpty());
        verifyNoInteractions(investigationStepRepository);
    }
}
